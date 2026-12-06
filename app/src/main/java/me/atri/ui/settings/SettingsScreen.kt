package me.atri.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.atri.utils.FileUtils.clearAtriAvatarImages
import me.atri.utils.FileUtils.clearBackgroundImages
import me.atri.utils.FileUtils.saveAtriAvatar
import me.atri.utils.FileUtils.saveBackgroundImage
import org.koin.androidx.compose.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    viewModel: SettingsViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val backgroundPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) { context.saveBackgroundImage(uri) }
                if (!saved.isNullOrBlank()) {
                    viewModel.updateBackground(saved)
                }
            }
        }
    }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) { context.saveAtriAvatar(uri) }
                if (!saved.isNullOrBlank()) {
                    viewModel.updateAvatar(saved)
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        containerColor = Color.Transparent
    ) { paddingValues ->
        var showClearConfirm by remember { mutableStateOf(false) }
        var showModelDialog by remember { mutableStateOf(false) }
        var userNameDraft by rememberSaveable { mutableStateOf<String?>(null) }
        var apiUrlDraft by rememberSaveable { mutableStateOf<String?>(null) }
        var apiKeyDraft by remember { mutableStateOf<String?>(null) }
        var modelDraft by rememberSaveable { mutableStateOf<String?>(null) }
        val userName = userNameDraft ?: uiState.userName
        val apiUrl = apiUrlDraft ?: uiState.apiUrl
        val apiKey = apiKeyDraft ?: uiState.apiKey
        val modelName = modelDraft ?: uiState.modelName

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                tonalElevation = 1.dp,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "我的名字",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = userName,
                        onValueChange = { userNameDraft = it },
                        placeholder = { Text("夏生") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Button(
                        onClick = { viewModel.updateUserName(userName) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = userName.isNotBlank()
                    ) {
                        Text("保存名字")
                    }
                }
            }

            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                tonalElevation = 1.dp,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "模型连接",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = apiUrl,
                        onValueChange = { apiUrlDraft = it },
                        label = { Text("Base URL") },
                        placeholder = { Text("https://api.openai.com/v1") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Button(
                        onClick = { viewModel.updateApiUrl(apiUrl) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !uiState.isLoading
                    ) {
                        Text(if (uiState.isLoading) "保存中..." else "保存 Base URL")
                    }
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKeyDraft = it },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        isError = uiState.apiKeyIssue != null,
                        supportingText = uiState.apiKeyIssue?.let { issue -> { Text(issue) } },
                        label = { Text("API Key") },
                        placeholder = { Text("sk-...") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Button(
                        onClick = { viewModel.updateApiKey(apiKey) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = apiKey.isNotBlank() || uiState.apiKey.isNotBlank() || uiState.apiKeyIssue != null
                    ) {
                        Text(if (apiKey.isBlank()) "清除 Key" else "保存 Key")
                    }
                    OutlinedTextField(
                        value = modelName,
                        onValueChange = { modelDraft = it },
                        label = { Text("模型") },
                        placeholder = { Text("deepseek-chat / gpt-4o-mini") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Button(
                        onClick = { viewModel.updateModelName(modelName) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = modelName.isNotBlank()
                    ) {
                        Text("保存模型")
                    }
                    Button(
                        onClick = {
                            viewModel.refreshModelList()
                            showModelDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (uiState.modelsLoading) "加载模型列表..." else "从接口获取模型列表")
                    }
                }
            }

            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                tonalElevation = 1.dp,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "头像",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (uiState.avatarPath.isNotBlank()) "已设置自定义头像" else "未设置头像",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { avatarPicker.launch("image/*") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("选择头像")
                    }
                    TextButton(
                        onClick = {
                            scope.launch(Dispatchers.IO) { context.clearAtriAvatarImages() }
                            viewModel.clearAvatar()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = uiState.avatarPath.isNotBlank()
                    ) {
                        Text("清除头像")
                    }
                }
            }

            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                tonalElevation = 1.dp,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "壁纸",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (uiState.backgroundPath.isNotBlank()) "已设置自定义壁纸" else "未设置壁纸",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { backgroundPicker.launch("image/*") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("选择壁纸")
                    }
                    TextButton(
                        onClick = {
                            scope.launch(Dispatchers.IO) { context.clearBackgroundImages() }
                            viewModel.clearBackground()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = uiState.backgroundPath.isNotBlank()
                    ) {
                        Text("清除壁纸")
                    }
                    Text(
                        text = "壁纸透明度：${"%.0f".format(uiState.backgroundOpacity * 100)}%（越低越清晰）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = uiState.backgroundOpacity,
                        onValueChange = { viewModel.updateBackgroundOpacity(it) },
                        valueRange = 0.0f..1.0f
                    )
                }
            }

            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                tonalElevation = 1.dp,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "本地数据",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "删除本地聊天、日记、待办和备忘录，保留模型配置和外观设置。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { showClearConfirm = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !uiState.isClearing
                    ) {
                        Text(if (uiState.isClearing) "清空中..." else "清空本地数据")
                    }
                }
            }

            uiState.statusMessage?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (showClearConfirm) {
                AlertDialog(
                    onDismissRequest = { showClearConfirm = false },
                    confirmButton = {
                        TextButton(onClick = {
                            showClearConfirm = false
                            viewModel.clearMemories()
                        }) {
                            Text("确认")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showClearConfirm = false }) {
                            Text("取消")
                        }
                    },
                    title = { Text("清空本地数据") },
                    text = { Text("这会永久删除本地聊天、日记、待办和备忘录。") }
                )
            }

            if (showModelDialog) {
                AlertDialog(
                    onDismissRequest = { showModelDialog = false },
                    confirmButton = {
                        TextButton(onClick = { showModelDialog = false }) {
                            Text("关闭")
                        }
                    },
                    title = { Text("选择模型") },
                    text = {
                        if (uiState.modelsLoading) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator()
                                Text("正在加载模型列表...")
                            }
                        } else if (uiState.availableModels.isEmpty()) {
                            Text(uiState.statusMessage ?: "没有获取到模型")
                        } else {
                            Column(
                                modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                uiState.availableModels.forEach { model ->
                                    TextButton(
                                        onClick = {
                                            modelDraft = model
                                            viewModel.updateModelName(model)
                                            showModelDialog = false
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(model)
                                    }
                                }
                            }
                        }
                    }
                )
            }
        }
    }
}
