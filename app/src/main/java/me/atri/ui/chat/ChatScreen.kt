package me.atri.ui.chat

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.atri.data.db.entity.MessageEntity
import me.atri.data.datastore.PreferencesStore
import me.atri.ui.components.AtriAvatar
import me.atri.ui.memo.MemoEditorSheet
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import me.atri.utils.TimeUtils

@Composable
fun TimestampText(timestamp: Long) {
    val bubbleColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = bubbleColor,
            tonalElevation = 0.dp
        ) {
            Text(
                text = formatMessageTime(timestamp),
                style = MaterialTheme.typography.labelMedium,
                color = textColor,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun DateHeader(label: String) {
    val bubbleColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f)
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = bubbleColor,
            tonalElevation = 0.dp
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = textColor,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }
    }
}

private data class SelectedMessageState(
    val message: MessageEntity,
    val anchorBounds: Rect?
)

@Composable
private fun DrawerHeader(
    welcomeState: ChatViewModel.WelcomeUiState,
    avatarPath: String
) {
    val preferencesStore: PreferencesStore = koinInject()
    val userName by preferencesStore.userName.collectAsStateWithLifecycle(initialValue = "夏生")
    val resolvedName = userName.ifBlank { "夏生" }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AtriAvatar(
            avatarPath = avatarPath,
            size = 96.dp,
            showGlow = true,
            placeholderText = "纱雾"
        )
        Text(text = resolvedName, style = MaterialTheme.typography.titleLarge)
        Text(
            text = welcomeState.greeting.ifBlank { buildTimeGreeting() },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun DrawerAction(text: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Text(text = text, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun DrawerDateHeader(totalDays: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.CalendarMonth,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "按日期浏览",
                style = MaterialTheme.typography.titleMedium
            )
        }
        Text(
            text = if (totalDays > 0) "$totalDays 天" else "暂无记录",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DrawerDateBrowser(
    sections: List<ChatDateSection>,
    modifier: Modifier = Modifier,
    onSelect: (ChatDateSection) -> Unit
) {
    val zoneId = remember { TimeUtils.CHINA_ZONE }
    val today = remember(zoneId) { LocalDate.now(zoneId) }
    if (sections.isEmpty()) {
        Box(
            modifier = modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "还没有聊天记录，先来和纱雾聊聊吧。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    } else {
        LazyColumn(
            modifier = modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(sections, key = { _, item -> item.date }) { _, section ->
                DateSectionCard(
                    section = section,
                    today = today
                ) {
                    onSelect(section)
                }
            }
        }
    }
}

@Composable
private fun DateSectionCard(
    section: ChatDateSection,
    today: LocalDate,
    onClick: () -> Unit
) {
    val yesterday = remember(today) { today.minusDays(1) }
    val background = when (section.date) {
        today -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        yesterday -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }
    val weekday = section.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = background,
        tonalElevation = if (section.date == today) 2.dp else 0.dp,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = section.label,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = weekday,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
            ) {
                Text(
                    text = "共 ${section.count} 条",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
fun ChatScreen(
    viewModel: ChatViewModel = koinViewModel(),
    onOpenSettings: () -> Unit = {},
    onOpenDiary: () -> Unit = {},
    onOpenPlanner: () -> Unit = {},
    welcomeDismissed: Boolean = false,
    onDismissWelcome: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val welcomeState by viewModel.welcomeUiState.collectAsStateWithLifecycle()
    val preferencesStore: PreferencesStore = koinInject()
    val avatarPath by preferencesStore.avatarPath.collectAsStateWithLifecycle(initialValue = "")
    val context = LocalContext.current
    var showMemoSheet by remember { mutableStateOf(false) }
    var memoDraftTitle by remember { mutableStateOf("") }
    var memoDraftContent by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    var jumpingToHistoryPosition by remember { mutableStateOf(false) }
    var selectedMessage by remember { mutableStateOf<SelectedMessageState?>(null) }
    var listBounds by remember { mutableStateOf<Rect?>(null) }
    var inputBarHeight by remember { mutableStateOf(0.dp) }
    var lastImePadding by remember { mutableStateOf(0.dp) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val showWelcome = !welcomeDismissed
    val latestVisibleMessageId = uiState.historyMessages.lastOrNull()?.id
    val showOlderButton = uiState.hasOlderMessages || uiState.isLoadingOlder

    val imeBottomPadding = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val navigationBarPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val isImeVisible = imeBottomPadding > 0.dp
    val inputBarBottomSpacing = 8.dp
    val baseBottomPadding = inputBarHeight + inputBarBottomSpacing + navigationBarPadding
    val listBottomPadding = if (isImeVisible) {
        imeBottomPadding + baseBottomPadding
    } else {
        baseBottomPadding
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    LaunchedEffect(latestVisibleMessageId, uiState.historyNavigation, showWelcome) {
        if (latestVisibleMessageId != null && !showWelcome) {
            val offset = if (showOlderButton) 1 else 0
            jumpingToHistoryPosition = true
            try {
                listState.scrollToItem(uiState.displayItems.lastIndex + offset)
            } finally {
                jumpingToHistoryPosition = false
            }
        }
    }

    LaunchedEffect(listState, showWelcome) {
        if (!showWelcome) {
            snapshotFlow {
                !jumpingToHistoryPosition && listState.isScrollInProgress && listState.firstVisibleItemIndex <= 2
            }
                .collect { nearTop ->
                    if (nearTop && !drawerState.isOpen) viewModel.loadOlderMessages()
                }
        }
    }

    LaunchedEffect(imeBottomPadding, showWelcome, uiState.displayItems.size) {
        if (showWelcome || uiState.displayItems.isEmpty()) {
            lastImePadding = imeBottomPadding
            return@LaunchedEffect
        }
        val delta = imeBottomPadding - lastImePadding
        if (delta > 0.dp) {
            listState.scrollBy(with(density) { delta.toPx() })
        }
        lastImePadding = imeBottomPadding
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface,
                drawerTonalElevation = 3.dp
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    DrawerHeader(welcomeState = welcomeState, avatarPath = avatarPath)
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    DrawerDateHeader(totalDays = uiState.dateSections.size)
                    DrawerDateBrowser(
                        sections = uiState.dateSections,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        onSelect = { section ->
                            scope.launch {
                                drawerState.close()
                                viewModel.openHistoryDate(section.date)
                            }
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(top = 8.dp))
                    if (uiState.historyDate != null) {
                        DrawerAction(text = "回到最新消息") {
                            scope.launch { drawerState.close() }
                            viewModel.returnToLatestHistory()
                        }
                    }
                    DrawerAction(text = "前往设置") {
                        scope.launch { drawerState.close() }
                        onOpenSettings()
                    }
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                if (!showWelcome) {
                    ChatTopBar(
                        status = uiState.currentStatus,
                        currentDateLabel = uiState.currentDateLabel,
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        onOpenDiary = onOpenDiary,
                        onOpenPlanner = onOpenPlanner
                    )
                }
            }
        ,
            containerColor = Color.Transparent
        ) { paddingValues ->
            var swipeOffset by remember { mutableStateOf(0f) }
            val swipeThreshold = 60f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .pointerInput(showWelcome, drawerState.isOpen) {
                        if (!showWelcome && !drawerState.isOpen) {
                            detectHorizontalDragGestures(
                                onDragStart = { swipeOffset = 0f },
                                onDragEnd = {
                                    if (swipeOffset < -swipeThreshold) {
                                        onOpenDiary()
                                    } else if (swipeOffset > swipeThreshold) {
                                        scope.launch { drawerState.open() }
                                    }
                                    swipeOffset = 0f
                                },
                                onDragCancel = { swipeOffset = 0f },
                                onHorizontalDrag = { _, dragAmount -> swipeOffset += dragAmount }
                            )
                        }
                    }
            ) {
                if (showWelcome) {
                    DailyWelcome(
                        state = welcomeState,
                        avatarPath = avatarPath,
                        onStartChat = onDismissWelcome
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("chat-history")
                            .onGloballyPositioned { listBounds = it.boundsInRoot() },
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 16.dp,
                            bottom = listBottomPadding
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (showOlderButton) {
                            item(key = "load-older") {
                                TextButton(
                                    onClick = viewModel::loadOlderMessages,
                                    enabled = !uiState.isLoadingOlder,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (uiState.isLoadingOlder) "正在加载…" else "加载更早的消息")
                                }
                            }
                        }
                        itemsIndexed(
                            uiState.displayItems,
                            key = { _, item ->
                                when (item) {
                                    is ChatItem.MessageItem -> item.message.id
                                    is ChatItem.DateHeaderItem -> "date-${item.date}"
                                }
                            }
                        ) { _, item ->
                            when (item) {
                                is ChatItem.DateHeaderItem -> DateHeader(label = item.label)
                                is ChatItem.MessageItem -> {
                                    Column {
                                        if (item.showTimestamp) {
                                            TimestampText(timestamp = item.message.timestamp)
                                        }
                                        MessageBubble(
                                            message = item.message,
                                            onLongPress = { pressed ->
                                                val anchor = listBounds?.let { bounds ->
                                                    val info = listState.layoutInfo.visibleItemsInfo
                                                        .firstOrNull { it.key == item.message.id }
                                                    info?.let {
                                                        Rect(
                                                            left = bounds.left,
                                                            top = bounds.top + it.offset,
                                                            right = bounds.right,
                                                            bottom = bounds.top + it.offset + it.size
                                                        )
                                                    }
                                                }
                                                selectedMessage = SelectedMessageState(pressed, anchor)
                                            },
                                            onVersionSwitch = { messageId, versionIndex ->
                                                viewModel.switchMessageVersion(messageId, versionIndex)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        if (uiState.historyDate != null) {
                            item(key = "latest-history") {
                                TextButton(onClick = viewModel::returnToLatestHistory, modifier = Modifier.fillMaxWidth()) {
                                    Text("回到最新消息")
                                }
                            }
                        }
                        if (uiState.isLoading) {
                            item { TypingIndicator() }
                        }
                    }
                }

                if (!showWelcome) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        MaterialTheme.colorScheme.background.copy(alpha = 0.8f),
                                        MaterialTheme.colorScheme.background
                                    ),
                                    startY = 0f,
                                    endY = 150f
                                )
                            )
                            .imePadding()
                            .navigationBarsPadding()
                            .padding(bottom = 8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coordinates ->
                                    val height = with(density) { coordinates.size.height.toDp() }
                                    if (height != inputBarHeight) {
                                        inputBarHeight = height
                                    }
                                }
                        ) {
                            InputBar(
                                enabled = !uiState.isLoading,
                                isProcessing = uiState.isLoading,
                                onCancelProcessing = { viewModel.cancelSending() },
                                onQuickMemo = {
                                    memoDraftTitle = ""
                                    memoDraftContent = ""
                                    showMemoSheet = true
                                },
                                onSendMessage = { content -> viewModel.sendMessage(content) }
                            )
                        }
                    }
                }

                uiState.error?.let { error ->
                    AtriErrorBanner(
                        message = error,
                        onDismiss = { viewModel.clearError() },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(16.dp)
                    )
                }
            }
        }
    }

    selectedMessage?.let { selection ->
        MessageActionOverlay(
            message = selection.message,
            anchorBounds = selection.anchorBounds,
            onDismiss = { selectedMessage = null },
            onEdit = { newContent ->
                viewModel.editMessage(selection.message, newContent)
                selectedMessage = null
            },
            onDelete = {
                viewModel.deleteMessage(selection.message.id)
                selectedMessage = null
            },
            onAddTodo = { content ->
                viewModel.addTodoFromChat(content)
                Toast.makeText(context, "已加入待办", Toast.LENGTH_SHORT).show()
                selectedMessage = null
            },
            onAddMemo = { content ->
                viewModel.addMemoFromChat(content)
                Toast.makeText(context, "我帮哥哥记好啦。", Toast.LENGTH_SHORT).show()
                selectedMessage = null
            },
            onRegenerate = {
                viewModel.regenerateMessage(selection.message)
                selectedMessage = null
            }
        )
    }
    if (showMemoSheet) {
        MemoEditorSheet(
            title = "快速备忘",
            initialTitle = memoDraftTitle,
            initialContent = memoDraftContent,
            onDismiss = { showMemoSheet = false },
            onConfirm = { title, content ->
                viewModel.addMemoQuick(title, content)
                showMemoSheet = false
                Toast.makeText(context, "我帮哥哥记好啦。", Toast.LENGTH_SHORT).show()
            }
        )
    }
    if (uiState.showRegeneratePrompt) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissRegeneratePrompt(false) },
            title = { Text("重新生成纱雾的回复？") },
            text = { Text("你编辑了消息，是否让纱雾重新回复？") },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissRegeneratePrompt(true) }) { Text("重新生成") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissRegeneratePrompt(false) }) { Text("保持原样") }
            }
        )
    }
}

@Composable
private fun AtriErrorBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        tonalElevation = 4.dp,
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "纱雾这边遇到点小问题~",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            TextButton(onClick = onDismiss) {
                Text("好")
            }
        }
    }
}










