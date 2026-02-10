@file:OptIn(ExperimentalMaterial3Api::class)

package me.atri.ui.planner

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.atri.data.db.entity.MemoEntity
import me.atri.data.db.entity.TodoEntity
import me.atri.ui.memo.MemoEditorSheet
import org.koin.androidx.compose.koinViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import me.atri.utils.TimeUtils

private enum class PlannerTab(val title: String) {
    TODO("\u5f85\u529e\u6e05\u5355"),
    MEMO("\u5907\u5fd8\u5f55")
}

private enum class TodoFilter(val label: String) {
    TODAY("\u4eca\u5929"),
    ALL("\u5168\u90e8")
}

@Composable
fun PlannerScreen(
    onNavigateBack: () -> Unit,
    viewModel: PlannerViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableStateOf(PlannerTab.TODO) }
    var todoFilter by rememberSaveable { mutableStateOf(TodoFilter.TODAY) }
    var showTodoDialog by remember { mutableStateOf(false) }
    var showMemoSheet by remember { mutableStateOf(false) }
    var editingTodo by remember { mutableStateOf<TodoEntity?>(null) }
    var editingMemo by remember { mutableStateOf<MemoEntity?>(null) }
    var pendingDeleteTodo by remember { mutableStateOf<TodoEntity?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val todayTotal = uiState.todayTodos.size
    val todayDone = uiState.todayTodos.count { it.isDone }

    Scaffold(
        topBar = {
            PlannerTopBar(
                selectedTab = selectedTab,
                onNavigateBack = onNavigateBack,
                onAdd = {
                    when (selectedTab) {
                        PlannerTab.TODO -> showTodoDialog = true
                        PlannerTab.MEMO -> showMemoSheet = true
                    }
                }
            )
        }
    ,
        containerColor = Color.Transparent
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            PlannerHeroCard(
                todayDone = todayDone,
                todayTotal = todayTotal,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )

            PlannerTabRow(
                selectedTab = selectedTab,
                onTabSelected = { selectedTab = it },
                modifier = Modifier.padding(horizontal = 12.dp)
            )

            when (selectedTab) {
                PlannerTab.TODO -> {
                    TodoTabContent(
                        todayTodos = uiState.todayTodos,
                        allTodos = uiState.allTodos,
                        filter = todoFilter,
                        onFilterChange = { todoFilter = it },
                        onToggle = { todo, done -> viewModel.toggleTodo(todo, done) },
                        onDeleteRequest = { todo ->
                            pendingDeleteTodo = todo
                            showDeleteConfirm = true
                        },
                        onEdit = { todo ->
                            editingTodo = todo
                            showTodoDialog = true
                        }
                    )
                }
                PlannerTab.MEMO -> {
                    MemoTabContent(
                        memos = uiState.memos,
                        onDelete = { memo -> viewModel.deleteMemo(memo) },
                        onEdit = { memo ->
                            editingMemo = memo
                            showMemoSheet = true
                        },
                        onTogglePin = { memo, pinned -> viewModel.setPinned(memo, pinned) }
                    )
                }
            }
        }
    }

    if (showTodoDialog) {
        TodoEditorDialog(
            initialValue = editingTodo?.content.orEmpty(),
            title = if (editingTodo == null) "新增待办" else "编辑待办",
            onDismiss = {
                showTodoDialog = false
                editingTodo = null
            },
            onConfirm = { value ->
                val target = editingTodo
                if (target == null) {
                    viewModel.addTodo(value)
                } else {
                    viewModel.updateTodo(target, value)
                }
                showTodoDialog = false
                editingTodo = null
            }
        )
    }

    if (showMemoSheet) {
        MemoEditorSheet(
            title = if (editingMemo == null) "新增备忘" else "编辑备忘",
            initialTitle = editingMemo?.title.orEmpty(),
            initialContent = editingMemo?.content.orEmpty(),
            onDismiss = {
                showMemoSheet = false
                editingMemo = null
            },
            onConfirm = { title, content ->
                val target = editingMemo
                if (target == null) {
                    viewModel.addMemo(title, content)
                } else {
                    viewModel.updateMemo(target, title, content)
                }
                showMemoSheet = false
                editingMemo = null
            }
        )
    }
    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = {
                showDeleteConfirm = false
                pendingDeleteTodo = null
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDeleteTodo?.let { viewModel.deleteTodo(it) }
                    showDeleteConfirm = false
                    pendingDeleteTodo = null
                }) {
                    Text("\u5220\u9664")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    pendingDeleteTodo = null
                }) {
                    Text("\u53d6\u6d88")
                }
            },
            title = { Text("\u786e\u8ba4\u5220\u9664\u5f85\u529e") },
            text = { Text("\u5220\u9664\u540e\u65e0\u6cd5\u6062\u590d\uff0c\u786e\u5b9a\u8981\u5220\u9664\u5417\uff1f") }
        )
    }

}

@Composable
private fun PlannerTopBar(
    selectedTab: PlannerTab,
    onNavigateBack: () -> Unit,
    onAdd: () -> Unit
) {
    TopAppBar(
        title = {
            Column {
                Text("日程安排", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = if (selectedTab == PlannerTab.TODO) "把今天的想法收进清单" else "把灵感留在这里",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        navigationIcon = {
            IconButton(onClick = onNavigateBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
        },
        actions = {
            IconButton(onClick = onAdd) {
                Icon(Icons.Outlined.Add, contentDescription = "新增")
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
    )
}

@Composable
private fun PlannerHeroCard(
    todayDone: Int,
    todayTotal: Int,
    modifier: Modifier = Modifier
) {
    val progress = if (todayTotal == 0) 0f else todayDone.toFloat() / todayTotal
    val gradient = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
            MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f)
        )
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        tonalElevation = 1.dp
    ) {
        Box(
            modifier = Modifier
                .background(gradient)
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Text(
                            text = "今天的小清单",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = "完成 $todayDone / $todayTotal",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Text(
                            text = if (todayTotal == 0) "先写一个小目标" else "加油中...",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlannerTabRow(
    selectedTab: PlannerTab,
    onTabSelected: (PlannerTab) -> Unit,
    modifier: Modifier = Modifier
) {
    TabRow(
        selectedTabIndex = selectedTab.ordinal,
        modifier = modifier
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(18.dp)),
        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        divider = {}
    ) {
        PlannerTab.values().forEach { tab ->
            Tab(
                selected = selectedTab == tab,
                onClick = { onTabSelected(tab) },
                text = { Text(tab.title) }
            )
        }
    }
}

@Composable
private fun TodoTabContent(
    todayTodos: List<TodoEntity>,
    allTodos: List<TodoEntity>,
    filter: TodoFilter,
    onFilterChange: (TodoFilter) -> Unit,
    onToggle: (TodoEntity, Boolean) -> Unit,
    onDeleteRequest: (TodoEntity) -> Unit,
    onEdit: (TodoEntity) -> Unit
) {
    val expandedDates = remember { mutableStateMapOf<String, Boolean>() }
    val listItems = buildTodoListItems(filter, todayTodos, allTodos, expandedDates)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TodoFilterRow(filter = filter, onFilterChange = onFilterChange)
        }

        if (listItems.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.Edit,
                    title = "\u8fd8\u6ca1\u6709\u5f85\u529e",
                    message = "\u628a\u4eca\u5929\u60f3\u505a\u7684\u4e8b\u5199\u4e0b\u6765\uff0c\u5b8c\u6210\u65f6\u5c31\u80fd\u6253\u52fe\u5566\u3002"
                )
            }
        } else {
            items(listItems, key = { it.key }) { item ->
                when (item) {
                    is TodoListItem.Header -> TodoDateHeader(
                        label = item.label,
                        count = item.count,
                        expanded = item.expanded,
                        onToggle = { item.onToggle() }
                    )
                    is TodoListItem.Row -> TodoRow(
                        todo = item.todo,
                        showDate = filter == TodoFilter.ALL,
                        onToggle = onToggle,
                        onDeleteRequest = onDeleteRequest,
                        onEdit = onEdit
                    )
                }
            }
        }
    }
}

@Composable
private fun TodoFilterRow(
    filter: TodoFilter,
    onFilterChange: (TodoFilter) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TodoFilter.values().forEach { item ->
            FilterPill(
                text = item.label,
                selected = filter == item,
                onClick = { onFilterChange(item) }
            )
        }
    }
}

@Composable
private fun FilterPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
        tonalElevation = if (selected) 2.dp else 0.dp,
        modifier = Modifier.clickable { onClick() }
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun TodoDateHeader(
    label: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${count} \u9879",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TodoRow(
    todo: TodoEntity,
    showDate: Boolean,
    onToggle: (TodoEntity, Boolean) -> Unit,
    onDeleteRequest: (TodoEntity) -> Unit,
    onEdit: (TodoEntity) -> Unit
) {
    val textColor = if (todo.isDone) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val decoration = if (todo.isDone) TextDecoration.LineThrough else TextDecoration.None

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onEdit(todo) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Checkbox(
                checked = todo.isDone,
                onCheckedChange = { onToggle(todo, it) }
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = todo.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = textColor,
                    textDecoration = decoration,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (showDate) {
                    Text(
                        text = formatTodoDate(todo.date),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = { onDeleteRequest(todo) }) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = "删除待办",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun MemoTabContent(
    memos: List<MemoEntity>,
    onDelete: (MemoEntity) -> Unit,
    onEdit: (MemoEntity) -> Unit,
    onTogglePin: (MemoEntity, Boolean) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (memos.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.Edit,
                    title = "还没有备忘",
                    message = "想到什么就记下来，我会帮你收好。"
                )
            }
        } else {
            items(memos, key = { it.id }) { memo ->
                MemoCard(
                    memo = memo,
                    onDelete = onDelete,
                    onEdit = onEdit,
                    onTogglePin = onTogglePin
                )
            }
        }
    }
}

@Composable
private fun MemoCard(
    memo: MemoEntity,
    onDelete: (MemoEntity) -> Unit,
    onEdit: (MemoEntity) -> Unit,
    onTogglePin: (MemoEntity, Boolean) -> Unit
) {
    val title = memo.title.ifBlank {
        memo.content.lineSequence().firstOrNull()?.take(18) ?: "未命名备忘"
    }
    val snippet = memo.content.replace("\n", " ").trim().take(24)
    val pinIcon = Icons.Outlined.Edit
    val pinTint = if (memo.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onEdit(memo) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatMemoTime(memo.updatedAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { onTogglePin(memo, !memo.pinned) }) {
                        Icon(
                            imageVector = pinIcon,
                            contentDescription = if (memo.pinned) "取消置顶" else "置顶备忘",
                            tint = pinTint
                        )
                    }
                    IconButton(onClick = { onDelete(memo) }) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = "删除备忘",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (snippet.isNotBlank()) {
                Text(
                    text = snippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}@Composable
private fun EmptyStateCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    message: String
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.04f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TodoEditorDialog(
    initialValue: String,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(initialValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("写下今天想完成的事情") }
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

private sealed class TodoListItem(val key: String) {
    class Header(
        val dateKey: String,
        val label: String,
        val count: Int,
        val expanded: Boolean,
        val onToggle: () -> Unit
    ) : TodoListItem("header-$dateKey")

    class Row(val todo: TodoEntity) : TodoListItem("todo-${todo.id}")
}

private fun buildTodoListItems(
    filter: TodoFilter,
    todayTodos: List<TodoEntity>,
    allTodos: List<TodoEntity>,
    expandedDates: MutableMap<String, Boolean>
): List<TodoListItem> {
    val items = mutableListOf<TodoListItem>()
    if (filter == TodoFilter.TODAY) {
        todayTodos.forEach { todo ->
            items.add(TodoListItem.Row(todo))
        }
        return items
    }

    val grouped = allTodos.groupBy { it.date }
    grouped.keys.sortedDescending().forEach { date ->
        val isExpanded = expandedDates[date] ?: false
        items.add(
            TodoListItem.Header(
                dateKey = date,
                label = formatTodoDate(date),
                count = grouped[date].orEmpty().size,
                expanded = isExpanded,
                onToggle = { expandedDates[date] = !(expandedDates[date] ?: false) }
            )
        )
        if (isExpanded) {
            grouped[date].orEmpty().forEach { todo ->
                items.add(TodoListItem.Row(todo))
            }
        }
    }
    return items
}

private fun formatTodoDate(date: String): String {
    return runCatching {
        val parsed = LocalDate.parse(date)
        val weekday = parsed.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.CHINA)
        parsed.format(DateTimeFormatter.ofPattern("M月d日")) + " · " + weekday
    }.getOrElse { date }
}

private fun formatMemoTime(timestamp: Long): String {
    return runCatching {
        val zoneId = TimeUtils.CHINA_ZONE
        val date = Instant.ofEpochMilli(timestamp).atZone(zoneId).toLocalDateTime()
        date.format(DateTimeFormatter.ofPattern("yyyy/M/d HH:mm"))
    }.getOrElse { "" }
}












