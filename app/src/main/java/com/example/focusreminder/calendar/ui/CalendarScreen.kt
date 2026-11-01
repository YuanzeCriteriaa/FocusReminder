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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.example.focusreminder.calendar.data.CalendarReminderScheduler
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.CalendarTaskEntity
import java.time.LocalDate

@Composable
fun CalendarScreen(viewModel: CalendarViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var exactAllowed by remember {
        mutableStateOf(CalendarReminderScheduler.canScheduleExact(context))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                exactAllowed = CalendarReminderScheduler.canScheduleExact(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showNewTypeDialog by remember { mutableStateOf(false) }
    var showEventEditor by remember { mutableStateOf(false) }
    var showTaskEditor by remember { mutableStateOf(false) }
    var editingEvent by remember { mutableStateOf<CalendarEventEntity?>(null) }
    var editingTask by remember { mutableStateOf<CalendarTaskEntity?>(null) }
    var calendarExpanded by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Column(Modifier.padding(top = 12.dp)) {
                Text("日历", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "本地日程、截止任务与提醒",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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

            HorizontalDivider(Modifier.padding(top = 4.dp))

            val dayEvents = viewModel.dayEvents(state.selectedDate)
            val dayTasks = viewModel.dayTasks(state.selectedDate)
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
                    "${dayEvents.size} 日程 · ${dayTasks.size} 任务",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (dayEvents.isEmpty() && dayTasks.isEmpty()) {
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(24.dp)) {
                                Text(
                                    "这一天还没有安排",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    "点右下角「新建」添加日程或截止任务。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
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
                            SectionLabel("任务")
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
                    ) { Text("任务（有截止时间）") }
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
