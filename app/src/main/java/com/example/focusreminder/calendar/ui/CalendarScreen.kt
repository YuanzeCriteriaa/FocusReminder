package com.example.focusreminder.calendar.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.core.app.NotificationManagerCompat
import com.example.focusreminder.calendar.data.CalendarReminderScheduler
import com.example.focusreminder.calendar.data.ReminderOverviewItem
import com.example.focusreminder.calendar.data.ReminderRules
import com.example.focusreminder.calendar.data.ReminderScheduleCalculator
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.CalendarTaskEntity
import com.example.focusreminder.core.database.ReminderItemEntity
import com.example.focusreminder.core.database.TodoEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun CalendarScreen(viewModel: CalendarViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activeTodos by viewModel.activeTodos.collectAsStateWithLifecycle()
    val disabledTodos by viewModel.disabledTodos.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var exactAllowed by remember {
        mutableStateOf(CalendarReminderScheduler.canScheduleExact(context))
    }
    var notificationsAllowed by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                exactAllowed = CalendarReminderScheduler.canScheduleExact(context)
                notificationsAllowed = NotificationManagerCompat.from(context)
                    .areNotificationsEnabled()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showNewTypeDialog by remember { mutableStateOf(false) }
    var showEventEditor by remember { mutableStateOf(false) }
    var showTaskEditor by remember { mutableStateOf(false) }
    var showReminderEditor by remember { mutableStateOf(false) }
    var showTodoEditor by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var editingEvent by remember { mutableStateOf<CalendarEventEntity?>(null) }
    var editingTask by remember { mutableStateOf<CalendarTaskEntity?>(null) }
    var editingReminder by remember { mutableStateOf<ReminderItemEntity?>(null) }
    var editingTodo by remember { mutableStateOf<TodoEntity?>(null) }
    var calendarExpanded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        CalendarNavigation.requestedDate.collect { date ->
            if (date != null) {
                viewModel.selectDate(date)
                CalendarNavigation.consume()
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Column(Modifier.padding(top = 12.dp)) {
                Text("日历", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "本地日程、截止与代办",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SearchEntry(
                    modifier = Modifier.padding(top = 10.dp),
                    onClick = { showSearch = true }
                )
            }

            if (!exactAllowed) {
                ExactAlarmBanner(
                    onOpenSettings = {
                        val intent = Intent(
                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:${context.packageName}")
                        )
                        runCatching { context.startActivity(intent) }
                    }
                )
            }
            if (!notificationsAllowed) {
                NotificationPermissionBanner(
                    onOpenSettings = {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        runCatching { context.startActivity(intent) }
                    }
                )
            }

            MonthHeader(
                monthLabel = "${state.month.year} 年 ${state.month.monthValue} 月",
                expanded = calendarExpanded,
                onToggle = { calendarExpanded = !calendarExpanded },
                onPrev = { viewModel.changeMonth(-1) },
                onNext = { viewModel.changeMonth(1) },
                onToday = viewModel::goToday
            )

            WeekdayHeader()

            MonthGrid(
                state = state,
                viewModel = viewModel,
                expanded = calendarExpanded,
                onSelect = viewModel::selectDate
            )

            ReminderOverviewCard(
                items = viewModel.reminderOverview(),
                onEdit = { id ->
                    viewModel.state.value.reminders.firstOrNull { it.id == id }?.let {
                        editingReminder = it
                        showReminderEditor = true
                    }
                },
                onToggle = viewModel::setReminderEnabled,
                onComplete = viewModel::completePendingReminder,
                onSnooze = viewModel::snoozePendingReminder,
                onSkip = viewModel::skipPendingReminder
            )

            HorizontalDivider(Modifier.padding(top = 4.dp))

            val dayEvents = viewModel.dayEvents(state.selectedDate)
            val dayTasks = viewModel.dayTasks(state.selectedDate)
            val dayReminders = viewModel.dayReminders(state.selectedDate)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    viewModel.dateLabel(state.selectedDate),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "${dayEvents.size} 日程 · ${dayTasks.size} 截止 · ${dayReminders.size} 提醒",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (dayEvents.isEmpty() && dayTasks.isEmpty() && dayReminders.isEmpty()) {
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(24.dp)) {
                                Text(
                                    "这一天还没有安排",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    "点右下角「新建」添加日程、截止、代办或提醒。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    if (dayReminders.isNotEmpty()) {
                        item {
                            SectionLabel("提醒")
                        }
                        items(dayReminders, key = { "reminder-${it.reminder.id}" }) { reminder ->
                            ReminderRow(
                                item = reminder,
                                onClick = {
                                    editingReminder = reminder.reminder
                                    showReminderEditor = true
                                }
                            )
                        }
                    }
                    if (dayEvents.isNotEmpty()) {
                        item {
                            SectionLabel("日程")
                        }
                        items(dayEvents, key = { "event-${it.id}" }) { event ->
                            EventRow(
                                event = event,
                                timeText = viewModel.timeRange(event),
                                categoryName = viewModel.categoryName(event.categoryId),
                                categoryColor = categoryColor(
                                    viewModel.categoryColor(event.categoryId)
                                ),
                                onClick = {
                                    editingEvent = event
                                    showEventEditor = true
                                }
                            )
                        }
                    }
                    if (dayTasks.isNotEmpty()) {
                        item {
                            SectionLabel("截止")
                        }
                        items(dayTasks, key = { "task-${it.id}" }) { task ->
                            TaskRow(
                                task = task,
                                timeText = viewModel.taskTime(task),
                                categoryName = viewModel.categoryName(task.categoryId),
                                onToggle = {
                                    viewModel.setTaskCompleted(task.id, task.completedAt == null)
                                },
                                onClick = {
                                    editingTask = task
                                    showTaskEditor = true
                                }
                            )
                        }
                    }
                    if (activeTodos.isNotEmpty()) {
                        item {
                            SectionLabel("代办")
                        }
                        items(activeTodos, key = { "todo-${it.id}" }) { todo ->
                            TodoRow(
                                todo = todo,
                                onToggle = {
                                    viewModel.setTodoEnabled(todo.id, !todo.enabled)
                                },
                                onComplete = { viewModel.completeTodo(todo.id) },
                                onClick = {
                                    editingTodo = todo
                                    showTodoEditor = true
                                }
                            )
                        }
                    }
                    if (disabledTodos.isNotEmpty()) {
                        item {
                            SectionLabel("已停用")
                        }
                        items(disabledTodos, key = { "todo-disabled-${it.id}" }) { todo ->
                            TodoRow(
                                todo = todo,
                                onToggle = {
                                    viewModel.setTodoEnabled(todo.id, !todo.enabled)
                                },
                                onComplete = { viewModel.completeTodo(todo.id) },
                                onClick = {
                                    editingTodo = todo
                                    showTodoEditor = true
                                }
                            )
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showNewTypeDialog = true },
            icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
            text = { Text("新建") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        )
    }

    if (showNewTypeDialog) {
        AlertDialog(
            onDismissRequest = { showNewTypeDialog = false },
            title = { Text("新建") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            editingEvent = null
                            showNewTypeDialog = false
                            showEventEditor = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("日程（有开始和结束时间）") }
                    TextButton(
                        onClick = {
                            editingTask = null
                            showNewTypeDialog = false
                            showTaskEditor = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("截止（有截止时间）") }
                    TextButton(
                        onClick = {
                            editingTodo = null
                            showNewTypeDialog = false
                            showTodoEditor = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("代办（做完即止的一次性待办）") }
                    TextButton(
                        onClick = {
                            editingReminder = null
                            showNewTypeDialog = false
                            showReminderEditor = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("提醒（到点持续通知）") }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNewTypeDialog = false }) { Text("取消") }
            }
        )
    }

    if (showEventEditor) {
        CalendarEventEditorDialog(
            event = editingEvent,
            initialDate = state.selectedDate,
            categories = state.categories,
            viewModel = viewModel,
            onDismiss = {
                showEventEditor = false
                editingEvent = null
            }
        )
    }

    if (showTaskEditor) {
        CalendarTaskEditorDialog(
            task = editingTask,
            initialDate = state.selectedDate,
            categories = state.categories,
            viewModel = viewModel,
            onDismiss = {
                showTaskEditor = false
                editingTask = null
            }
        )
    }

    if (showReminderEditor) {
        ReminderEditorDialog(
            reminder = editingReminder,
            initialDate = state.selectedDate,
            viewModel = viewModel,
            onDismiss = {
                showReminderEditor = false
                editingReminder = null
            }
        )
    }

    if (showTodoEditor) {
        TodoEditorDialog(
            initial = editingTodo,
            onDismiss = {
                showTodoEditor = false
                editingTodo = null
            },
            onSave = viewModel::saveTodo,
            onDelete = viewModel::deleteTodo
        )
    }

    if (showSearch) {
        CalendarSearchDialog(
            viewModel = viewModel,
            onDismiss = { showSearch = false },
            onSelectEvent = {
                showSearch = false
                editingEvent = it
                showEventEditor = true
            },
            onSelectTask = {
                showSearch = false
                editingTask = it
                showTaskEditor = true
            },
            onSelectReminder = {
                showSearch = false
                editingReminder = it
                showReminderEditor = true
            },
            onSelectTodo = {
                showSearch = false
                editingTodo = it
                showTodoEditor = true
            }
        )
    }
}

@Composable
private fun ExactAlarmBanner(onOpenSettings: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "提醒可能延迟，需开启「闹钟和提醒」权限。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onOpenSettings) { Text("去开启") }
        }
    }
}

@Composable
private fun NotificationPermissionBanner(onOpenSettings: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "通知权限未开启，提醒无法弹出通知。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onOpenSettings) { Text("去开启") }
        }
    }
}

@Composable
private fun MonthHeader(
    monthLabel: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onPrev) { Text("‹") }
        Text(
            monthLabel,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        TextButton(onClick = onNext) { Text("›") }
        TextButton(onClick = onToday) { Text("今天") }
        TextButton(onClick = onToggle) { Text(if (expanded) "收起" else "展开") }
    }
}

@Composable
private fun WeekdayHeader() {
    Row(Modifier.fillMaxWidth()) {
        (1..7).forEach { dayOfWeek ->
            Text(
                CalendarViewModel.weekdayShort(dayOfWeek),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun MonthGrid(
    state: CalendarUiState,
    viewModel: CalendarViewModel,
    expanded: Boolean,
    onSelect: (LocalDate) -> Unit
) {
    val month = state.month
    val cells = if (expanded) {
        val first = month.atDay(1)
        val leading = first.dayOfWeek.value - 1
        val cellCount = leading + month.lengthOfMonth()
        val rows = (cellCount + 6) / 7
        val firstCell = first.minusDays(leading.toLong())
        (0 until rows * 7).map { firstCell.plusDays(it.toLong()) }
    } else {
        val weekStart = state.selectedDate.minusDays(
            (state.selectedDate.dayOfWeek.value - 1).toLong()
        )
        (0..6).map { weekStart.plusDays(it.toLong()) }
    }
    val eventDates = viewModel.eventDates()
    val taskDates = viewModel.taskDates()
    val reminderDates = viewModel.reminderDatesInVisibleRange()
    val today = LocalDate.now()

    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    DayCell(
                        modifier = Modifier.weight(1f),
                        date = date,
                        inMonth = date.month == month.month,
                        selected = date == state.selectedDate,
                        today = date == today,
                        hasEvent = date in eventDates,
                        hasTask = date in taskDates,
                        hasReminder = date in reminderDates,
                        onClick = { onSelect(date) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    modifier: Modifier = Modifier,
    date: LocalDate,
    inMonth: Boolean,
    selected: Boolean,
    today: Boolean,
    hasEvent: Boolean,
    hasTask: Boolean,
    hasReminder: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    val background = when {
        selected -> MaterialTheme.colorScheme.primaryContainer
        else -> Color.Transparent
    }
    val textColor = when {
        selected -> MaterialTheme.colorScheme.onPrimaryContainer
        !inMonth -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        else -> MaterialTheme.colorScheme.onSurface
    }
    Box(
        modifier = modifier
            .height(38.dp)
            .padding(1.dp)
            .clip(shape)
            .background(background)
            .then(
                if (today && !selected) {
                    Modifier.border(1.dp, MaterialTheme.colorScheme.primary, shape)
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                date.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (today || selected) FontWeight.SemiBold else FontWeight.Normal,
                color = textColor
            )
            Row(
                modifier = Modifier.height(5.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (hasEvent) {
                    Box(
                        Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
                if (hasTask) {
                    Box(
                        Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFF9A825))
                    )
                }
                if (hasReminder) {
                    Box(
                        Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF7B1FA2))
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun EventRow(
    event: CalendarEventEntity,
    timeText: String,
    categoryName: String,
    categoryColor: Color,
    onClick: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .width(4.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(categoryColor)
            )
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    event.title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    buildString {
                        append(timeText)
                        append(" · ")
                        append(categoryName)
                        event.location?.takeIf { it.isNotBlank() }?.let {
                            append(" · ")
                            append(it)
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TaskRow(
    task: CalendarTaskEntity,
    timeText: String,
    categoryName: String,
    onToggle: () -> Unit,
    onClick: () -> Unit
) {
    val completed = task.completedAt != null
    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = completed, onCheckedChange = { onToggle() })
            Column(Modifier.weight(1f)) {
                Text(
                    task.title,
                    style = MaterialTheme.typography.bodyLarge,
                    textDecoration = if (completed) TextDecoration.LineThrough else null,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    buildString {
                        append(timeText)
                        append(" · ")
                        append(priorityLabel(task.priority))
                        append(" · ")
                        append(categoryName)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (completed) {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

private fun priorityLabel(priority: String): String = when (priority) {
    "HIGH" -> "高优先级"
    "LOW" -> "低优先级"
    else -> "中优先级"
}

@Composable
private fun categoryColor(hex: String?): Color {
    if (hex.isNullOrBlank()) return MaterialTheme.colorScheme.primary
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: IllegalArgumentException) {
        MaterialTheme.colorScheme.primary
    }
}

@Composable
private fun SearchEntry(modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Outlined.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "搜索日程、截止、代办、提醒",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 10.dp)
            )
        }
    }
}

@Composable
private fun ReminderOverviewCard(
    items: List<ReminderOverviewItem>,
    onEdit: (Long) -> Unit,
    onToggle: (Long, Boolean) -> Unit,
    onComplete: (Long) -> Unit,
    onSnooze: (Long) -> Unit,
    onSkip: (Long) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val pending = items.filter { it.status == "待确认" }
    val today = items.filter { it.enabled && it.status != "待确认" && it.isToday }
    val future = items.filter {
        it.enabled && it.status != "待确认" && !it.isToday && !it.isPast
    }
    val past = items.filter {
        it.enabled && it.status != "待确认" && it.isPast
    }
    val disabled = items.filter { !it.enabled }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("提醒总览", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (items.isEmpty()) {
                            "还没有提醒"
                        } else {
                            "共 ${items.size} 条 · ${pending.size} 条待确认"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "收起" else "展开")
                }
            }
            if (expanded) {
                if (items.isEmpty()) {
                    Text(
                        "新建提醒后会显示在这里。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OverviewGroup("待确认", pending, onEdit, onToggle, onComplete, onSnooze, onSkip)
                        OverviewGroup("今天", today, onEdit, onToggle)
                        OverviewGroup("未来", future, onEdit, onToggle)
                        OverviewGroup("历史", past, onEdit, onToggle)
                        OverviewGroup("已停用", disabled, onEdit, onToggle)
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewGroup(
    label: String,
    items: List<ReminderOverviewItem>,
    onEdit: (Long) -> Unit,
    onToggle: (Long, Boolean) -> Unit,
    onComplete: ((Long) -> Unit)? = null,
    onSnooze: ((Long) -> Unit)? = null,
    onSkip: ((Long) -> Unit)? = null
) {
    if (items.isEmpty()) return
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp)
    )
    items.forEach { item ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onEdit(item.reminderId) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Outlined.Notifications,
                    contentDescription = null,
                    tint = Color(0xFF7B1FA2),
                    modifier = Modifier.size(18.dp)
                )
                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    Text(
                        item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        buildString {
                            append(item.status)
                            item.nextTriggerAt?.let {
                                append(" · ")
                                append(overviewTimeText(it))
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = item.enabled,
                    onCheckedChange = { onToggle(item.reminderId, it) }
                )
            }
            // 强提醒后通知上没有操作按钮，待确认条目在这里完成/延后/跳过。
            if (onComplete != null && onSnooze != null && onSkip != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = { onComplete(item.reminderId) }) {
                        Text("完成", style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(onClick = { onSnooze(item.reminderId) }) {
                        Text("延后", style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(onClick = { onSkip(item.reminderId) }) {
                        Text("跳过", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReminderRow(item: DayReminderItem, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .width(4.dp)
                    .height(42.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xFF7B1FA2))
            )
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    reminderTitle(item.reminder),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                item.reminder.notes?.takeIf { it.isNotBlank() }?.let { note ->
                    Text(
                        note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    buildString {
                        append(ReminderScheduleCalculator.summary(item.reminder))
                        append(" · ")
                        append(item.status)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (item.status == "待确认" || item.status == "未确认") {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun reminderTitle(item: ReminderItemEntity): String =
    item.title?.takeIf { it.isNotBlank() } ?: "提醒"

private fun overviewTimeText(millis: Long): String {
    val value = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    val today = LocalDate.now()
    return if (value.toLocalDate() == today) {
        "今天 " + value.format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()))
    } else {
        value.format(DateTimeFormatter.ofPattern("M 月 d 日 HH:mm", Locale.getDefault()))
    }
}
