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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.core.app.NotificationManagerCompat
import com.example.focusreminder.ai.AiAssistantNavigation
import com.example.focusreminder.ai.AiContextTab
import com.example.focusreminder.calendar.data.CalendarReminderScheduler
import com.example.focusreminder.calendar.data.ReminderInput
import com.example.focusreminder.calendar.data.ReminderOverviewItem
import com.example.focusreminder.calendar.data.ReminderRules
import com.example.focusreminder.calendar.data.ReminderScheduleCalculator
import com.example.focusreminder.assignment.data.AssignmentLogic
import com.example.focusreminder.assignment.ui.AssignmentEditorDialog
import com.example.focusreminder.core.database.AssignmentEntity
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.CalendarTaskEntity
import com.example.focusreminder.core.database.ReminderItemEntity
import com.example.focusreminder.core.database.TodoEntity
import com.example.focusreminder.focustimer.data.FocusLinkedItem
import com.example.focusreminder.focustimer.ui.FocusTimerNavigation
import com.example.focusreminder.focustimer.ui.FocusTimerPrefillRequest
import com.example.focusreminder.ui.ShellNavigation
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
    val completedTodos by viewModel.completedTodos.collectAsStateWithLifecycle()
    val allAssignments by viewModel.assignments.collectAsStateWithLifecycle()
    val unfinishedAssignments = remember(allAssignments) {
        allAssignments.filter { it.completedAt == null }
    }
    val completedAssignments = remember(allAssignments) {
        allAssignments.filter { it.completedAt != null }
    }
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

    // 弹窗状态收敛为单个 sealed interface，同一时刻至多一个弹窗在展示。
    var activeDialog by remember { mutableStateOf<CalendarDialog?>(null) }
    // v2.9.14：强提醒按名管理（日历右上角入口）
    var showStrongManager by rememberSaveable { mutableStateOf(false) }

    // 派生数据全部 remember：过滤/分类查询只在相关 state 变化时重算，避免每次重组全量扫描。
    val overviewReminders = remember(
        state.reminders, state.pendingReminderOccurrences, state.reminderOccurrences
    ) { viewModel.reminderOverview() }

    LaunchedEffect(Unit) {
        CalendarNavigation.requestedDate.collect { date ->
            if (date != null) {
                viewModel.selectDate(date)
                CalendarNavigation.consume()
            }
        }
    }

    val pagerState = rememberPagerState(pageCount = { 2 })

    // C 今日课表卡直达：widget 跳转带 calendar_page，翻到 Outlook 课表页
    LaunchedEffect(Unit) {
        CalendarPageNavigation.requestedPage.collect { page ->
            if (page != null && page in 0..1) {
                pagerState.animateScrollToPage(page)
                CalendarPageNavigation.consume()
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("日历", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "左右滑动查看 Outlook 日历",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    // v2.9.14：强提醒按名管理入口；v2.11.0 加 Tune 图标（通知规则收编后弹窗兼管通知规则）
                    IconButton(
                        onClick = {
                            AiAssistantNavigation.openNewSession(
                                contextModule = AiContextTab.CALENDAR,
                                referenceDateIso = state.selectedDate.toString()
                            )
                        }
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = "生活参谋")
                    }
                    TextButton(onClick = { showStrongManager = true }) {
                        Icon(Icons.Outlined.Tune, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("管理")
                    }
                }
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

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f)
            ) { page ->
                if (page == 0) {
                    CalendarMainPage(
                        viewModel = viewModel,
                        state = state,
                        activeTodos = activeTodos,
                        disabledTodos = disabledTodos,
                        completedTodos = completedTodos,
                        overviewReminders = overviewReminders,
                        assignments = unfinishedAssignments,
                        completedAssignments = completedAssignments,
                        onOpenDialog = { activeDialog = it }
                    )
                } else {
                    IcsCalendarPage(viewModel = viewModel, state = state)
                }
            }

            // 页面指示点
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                repeat(2) { index ->
                    Box(
                        Modifier
                            .padding(horizontal = 4.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (pagerState.currentPage == index) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                        .copy(alpha = 0.3f)
                                }
                            )
                    )
                }
            }
        }

        if (pagerState.currentPage == 0) {
            ExtendedFloatingActionButton(
                onClick = { activeDialog = CalendarDialog.NewType },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text("新建") },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            )
        }
    }
    val startFocusFromItem: (FocusLinkedItem) -> Unit = { linked ->
        FocusTimerNavigation.requestPrefill(FocusTimerPrefillRequest(linkedItem = linked))
        activeDialog = null
        ShellNavigation.request("focusPlaceholder")
    }
    when (val dialog = activeDialog) {
        CalendarDialog.NewType -> AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text("新建") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { activeDialog = CalendarDialog.EventEditor(null) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("日程（一段时间）") }
                    TextButton(
                        onClick = { activeDialog = CalendarDialog.TaskEditor(null) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("截止（结束时间）") }
                    TextButton(
                        onClick = { activeDialog = CalendarDialog.TodoEditor(null) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("待办（做完即止）") }
                    TextButton(
                        onClick = { activeDialog = CalendarDialog.ReminderEditor(null) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("提醒（持续通知）") }
                    TextButton(
                        onClick = { activeDialog = CalendarDialog.AssignmentEditor(null) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("作业（常驻提醒）") }
                }
            },
            confirmButton = {
                TextButton(onClick = { activeDialog = null }) { Text("取消") }
            }
        )

        is CalendarDialog.EventEditor -> CalendarEventEditorDialog(
            event = dialog.event,
            initialDate = state.selectedDate,
            categories = state.categories,
            viewModel = viewModel,
            onDismiss = { activeDialog = null },
            onStartFocus = startFocusFromItem
        )

        is CalendarDialog.TaskEditor -> CalendarTaskEditorDialog(
            task = dialog.task,
            initialDate = state.selectedDate,
            categories = state.categories,
            viewModel = viewModel,
            onDismiss = { activeDialog = null },
            onStartFocus = startFocusFromItem
        )

        is CalendarDialog.ReminderEditor -> ReminderEditorDialog(
            reminder = dialog.reminder,
            initialDate = state.selectedDate,
            viewModel = viewModel,
            onDismiss = { activeDialog = null },
            conflictChecker = { input ->
                viewModel.icsConflictsForInstants(reminderConflictInstants(input))
            }
        )

        is CalendarDialog.TodoEditor -> TodoEditorDialog(
            initial = dialog.todo,
            onDismiss = { activeDialog = null },
            onSave = viewModel::saveTodo,
            onDelete = viewModel::deleteTodo,
            conflictChecker = viewModel::icsConflictsForTodo,
            onScheduleEvent = viewModel::saveEvent,
            onStartFocus = startFocusFromItem
        )

        is CalendarDialog.AssignmentEditor -> AssignmentEditorDialog(
            assignment = dialog.assignment,
            onDismiss = { activeDialog = null },
            onSave = viewModel::saveAssignment,
            onDelete = viewModel::deleteAssignment,
            onScheduleEvent = viewModel::saveEvent,
            onStartFocus = startFocusFromItem
        )

        CalendarDialog.Search -> CalendarSearchDialog(
            viewModel = viewModel,
            onDismiss = { activeDialog = null },
            onSelectEvent = { activeDialog = CalendarDialog.EventEditor(it) },
            onSelectTask = { activeDialog = CalendarDialog.TaskEditor(it) },
            onSelectReminder = { activeDialog = CalendarDialog.ReminderEditor(it) },
            onSelectTodo = { activeDialog = CalendarDialog.TodoEditor(it) }
        )

        CalendarDialog.History -> HistoryDialog(
            events = state.events,
            tasks = state.tasks,
            reminderItems = overviewReminders,
            completedTodos = completedTodos,
            monthLabel = "${state.month.year} 年 ${state.month.monthValue} 月",
            eventTime = viewModel::timeRange,
            taskTime = viewModel::taskTime,
            onEventEdit = { activeDialog = CalendarDialog.EventEditor(it) },
            onTaskEdit = { activeDialog = CalendarDialog.TaskEditor(it) },
            onTaskToggle = { task ->
                viewModel.setTaskCompleted(task.id, task.completedAt == null)
            },
            onReminderEdit = { id ->
                viewModel.state.value.reminders.firstOrNull { it.id == id }?.let {
                    activeDialog = CalendarDialog.ReminderEditor(it)
                }
            },
            onReminderToggle = viewModel::setReminderEnabled,
            onTodoEdit = { activeDialog = CalendarDialog.TodoEditor(it) },
            onTodoUndo = viewModel::undoCompleteTodo,
            onTodoClearCompleted = viewModel::clearCompletedTodos,
            onDismiss = { activeDialog = null }
        )
        null -> {}
    }

    // v2.9.14：强提醒按名管理弹窗（日历右上角「管理」）
    if (showStrongManager) {
        StrongRuleManagerDialog(
            viewModel = viewModel,
            onDismiss = { showStrongManager = false }
        )
    }
}

/** 日历第一页：月网格 + 总览卡 + 选中日列表（自建日程/截止/提醒/待办）。 */
@Composable
private fun CalendarMainPage(
    viewModel: CalendarViewModel,
    state: CalendarUiState,
    activeTodos: List<TodoEntity>,
    disabledTodos: List<TodoEntity>,
    completedTodos: List<TodoEntity>,
    overviewReminders: List<ReminderOverviewItem>,
    assignments: List<AssignmentEntity>,
    completedAssignments: List<AssignmentEntity>,
    onOpenDialog: (CalendarDialog) -> Unit
) {
    var calendarExpanded by rememberSaveable { mutableStateOf(false) }
    val selectedDate = state.selectedDate
    val listState = rememberLazyListState()
    LaunchedEffect(selectedDate) {
        listState.scrollToItem(0)
    }
    val dayEvents = remember(state.events, selectedDate) { viewModel.dayEvents(selectedDate) }
    val dayTasks = remember(state.tasks, selectedDate) { viewModel.dayTasks(selectedDate) }
    val dayReminders = remember(
        state.reminders, state.pendingReminderOccurrences, selectedDate
    ) { viewModel.dayReminders(selectedDate) }
    val categoryNames = remember(state.categories) {
        state.categories.associate { it.id to it.name }
    }
    val categoryColors = remember(state.categories) {
        state.categories.mapNotNull { c -> c.color?.let { c.id to it } }.toMap()
    }

    Column {
        SearchEntry(
            modifier = Modifier.padding(top = 10.dp),
            onClick = { onOpenDialog(CalendarDialog.Search) }
        )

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

        OverviewCard(
            events = state.events,
            tasks = state.tasks,
            reminderItems = overviewReminders,
            activeTodos = activeTodos,
            completedTodos = completedTodos,
            assignments = assignments,
            eventTime = viewModel::timeRange,
            taskTime = viewModel::taskTime,
            onOpenHistory = { onOpenDialog(CalendarDialog.History) },
            onEventEdit = { event -> onOpenDialog(CalendarDialog.EventEditor(event)) },
            onTaskEdit = { task -> onOpenDialog(CalendarDialog.TaskEditor(task)) },
            onTaskToggle = { task ->
                viewModel.setTaskCompleted(task.id, task.completedAt == null)
            },
            onReminderEdit = { id ->
                viewModel.state.value.reminders.firstOrNull { it.id == id }?.let {
                    onOpenDialog(CalendarDialog.ReminderEditor(it))
                }
            },
            onReminderToggle = viewModel::setReminderEnabled,
            onReminderComplete = viewModel::completePendingReminder,
            onSnooze = viewModel::snoozePendingReminder,
            onSkip = viewModel::skipPendingReminder,
            onTodoEdit = { todo -> onOpenDialog(CalendarDialog.TodoEditor(todo)) },
            onAssignmentEdit = { assignment ->
                onOpenDialog(CalendarDialog.AssignmentEditor(assignment))
            }
        )

        HorizontalDivider(Modifier.padding(top = 4.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                viewModel.dateLabel(selectedDate),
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
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (dayEvents.isEmpty() && dayTasks.isEmpty() && dayReminders.isEmpty() &&
                activeTodos.isEmpty() && assignments.isEmpty() &&
                completedAssignments.isEmpty() && disabledTodos.isEmpty()
            ) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(24.dp)) {
                            Text(
                                "这一天还没有安排",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                "点右下角「新建」添加。",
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
                                onOpenDialog(CalendarDialog.ReminderEditor(reminder.reminder))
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
                            categoryName = categoryNames[event.categoryId] ?: "未分类",
                            categoryColor = categoryColor(
                                categoryColors[event.categoryId]
                            ),
                            onClick = {
                                onOpenDialog(CalendarDialog.EventEditor(event))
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
                            categoryName = categoryNames[task.categoryId] ?: "未分类",
                            onToggle = {
                                viewModel.setTaskCompleted(task.id, task.completedAt == null)
                            },
                            onClick = {
                                onOpenDialog(CalendarDialog.TaskEditor(task))
                            }
                        )
                    }
                }
                if (activeTodos.isNotEmpty()) {
                    item {
                        SectionLabel("待办")
                    }
                    items(activeTodos, key = { "todo-${it.id}" }) { todo ->
                        TodoRow(
                            todo = todo,
                            onToggle = {
                                viewModel.setTodoEnabled(todo.id, !todo.enabled)
                            },
                            onComplete = { viewModel.completeTodo(todo.id) },
                            onClick = {
                                onOpenDialog(CalendarDialog.TodoEditor(todo))
                            }
                        )
                    }
                }
                if (assignments.isNotEmpty() || completedAssignments.isNotEmpty()) {
                    item {
                        SectionLabel("作业")
                    }
                    items(assignments, key = { "assignment-${it.id}" }) { assignment ->
                        AssignmentRow(
                            assignment = assignment,
                            onComplete = { viewModel.completeAssignment(assignment.id) },
                            onClick = {
                                onOpenDialog(CalendarDialog.AssignmentEditor(assignment))
                            }
                        )
                    }
                    if (completedAssignments.isNotEmpty()) {
                        item(key = "assignment-completed") {
                            CompletedAssignmentsBlock(
                                completed = completedAssignments,
                                onUndo = viewModel::undoCompleteAssignment,
                                onEdit = { assignment ->
                                    onOpenDialog(CalendarDialog.AssignmentEditor(assignment))
                                }
                            )
                        }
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
                                onOpenDialog(CalendarDialog.TodoEditor(todo))
                            }
                        )
                    }
                }
            }
        }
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
internal fun MonthHeader(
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
internal fun WeekdayHeader() {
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
internal fun MonthGrid(
    state: CalendarUiState,
    viewModel: CalendarViewModel,
    expanded: Boolean,
    onSelect: (LocalDate) -> Unit,
    icsDates: Set<LocalDate> = emptySet()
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
    val eventDates = remember(state.events) { viewModel.eventDates() }
    val taskDates = remember(state.tasks) { viewModel.taskDates() }
    val reminderDates = remember(state.reminders, state.month) {
        viewModel.reminderDatesInVisibleRange()
    }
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
                        hasIcs = date in icsDates,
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
    hasIcs: Boolean = false,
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
                if (hasIcs) {
                    Box(
                        Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1E88E5))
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
                "搜索日程、截止、待办、提醒",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 10.dp)
            )
        }
    }
}

/** 日历页弹窗状态收敛：同一时刻至多展示一个。 */
private sealed interface CalendarDialog {
    data object NewType : CalendarDialog
    data class EventEditor(val event: CalendarEventEntity?) : CalendarDialog
    data class TaskEditor(val task: CalendarTaskEntity?) : CalendarDialog
    data class ReminderEditor(val reminder: ReminderItemEntity?) : CalendarDialog
    data class TodoEditor(val todo: TodoEntity?) : CalendarDialog
    data class AssignmentEditor(val assignment: AssignmentEntity?) : CalendarDialog
    data object Search : CalendarDialog
    data object History : CalendarDialog
}

/** 历史/已完成类数据的分组结果，总览卡入口计数与历史记录弹窗共用同一套过滤条件。 */
private data class HistoryBuckets(
    val pastEvents: List<CalendarEventEntity>,
    val doneTasks: List<CalendarTaskEntity>,
    val pastReminders: List<ReminderOverviewItem>,
    val disabledReminders: List<ReminderOverviewItem>
) {
    val total: Int
        get() = pastEvents.size + doneTasks.size + pastReminders.size + disabledReminders.size
}

private fun historyBuckets(
    events: List<CalendarEventEntity>,
    tasks: List<CalendarTaskEntity>,
    reminderItems: List<ReminderOverviewItem>
): HistoryBuckets {
    val dayStart = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    return HistoryBuckets(
        pastEvents = events.filter { it.endAt <= dayStart }.sortedByDescending { it.startAt },
        doneTasks = tasks.filter { it.completedAt != null }.sortedByDescending { it.completedAt },
        pastReminders = reminderItems.filter {
            it.enabled && it.status != "待确认" && it.isPast
        },
        disabledReminders = reminderItems.filter { !it.enabled }
    )
}

/**
 * 提醒与 Outlook 事件的冲突判定点：按提醒的日期/时间规则取未来 14 天内的
 * 触发时刻（仅显示型无触发，不参与冲突检测）。
 */
private fun reminderConflictInstants(input: ReminderInput): List<Long> {
    if (input.timeMode == ReminderRules.TIME_DISPLAY_ONLY) return emptyList()
    val zone = ZoneId.systemDefault()
    val item = ReminderItemEntity(
        dateMode = input.dateMode,
        startDate = input.startDate.toString(),
        endDate = input.endDate?.toString(),
        recurrenceType = input.recurrenceType,
        recurrenceWeekdays = input.recurrenceWeekdays.sorted().joinToString(","),
        timeMode = input.timeMode,
        timeMinutes = if (input.timeMode == ReminderRules.TIME_TIMES) {
            input.timesOfDay.distinct().sorted().joinToString(",")
        } else {
            null
        },
        intervalStartMinute = input.intervalStartMinute,
        intervalEndMinute = input.intervalEndMinute,
        intervalMinutes = input.intervalMinutes,
        advanceMinutes = input.advanceMinutes,
        snoozeMinutes = input.snoozeMinutes,
        maxSnooze = input.maxSnooze,
        dismissMode = input.dismissMode,
        enabled = input.enabled,
        createdAt = 0L,
        updatedAt = 0L,
        syncId = ""
    )
    val instants = ArrayList<Long>()
    var date = maxOf(input.startDate, LocalDate.now())
    repeat(14) {
        if (ReminderScheduleCalculator.matchesDate(item, date)) {
            ReminderScheduleCalculator.slotsOnDate(item, date, zone).forEach { slot ->
                instants += slot.scheduledAt
            }
        }
        date = date.plusDays(1)
    }
    return instants
}

@Composable
private fun OverviewCard(
    events: List<CalendarEventEntity>,
    tasks: List<CalendarTaskEntity>,
    reminderItems: List<ReminderOverviewItem>,
    activeTodos: List<TodoEntity>,
    completedTodos: List<TodoEntity>,
    assignments: List<AssignmentEntity>,
    eventTime: (CalendarEventEntity) -> String,
    taskTime: (CalendarTaskEntity) -> String,
    onOpenHistory: () -> Unit,
    onEventEdit: (CalendarEventEntity) -> Unit,
    onTaskEdit: (CalendarTaskEntity) -> Unit,
    onTaskToggle: (CalendarTaskEntity) -> Unit,
    onReminderEdit: (Long) -> Unit,
    onReminderToggle: (Long, Boolean) -> Unit,
    onReminderComplete: (Long) -> Unit,
    onSnooze: (Long) -> Unit,
    onSkip: (Long) -> Unit,
    onTodoEdit: (TodoEntity) -> Unit,
    onAssignmentEdit: (AssignmentEntity) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val dayStart = LocalDate.now().atStartOfDay(zone).toInstant().toEpochMilli()
    val dayEnd = LocalDate.now().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val todayEvents = events
        .filter { it.startAt < dayEnd && it.endAt > dayStart }
        .sortedBy { if (it.allDay) 0L else it.startAt }
    val futureEvents = events.filter { it.startAt >= dayEnd }.sortedBy { it.startAt }
    val history = historyBuckets(events, tasks, reminderItems)
    val pendingTasks = tasks.filter { it.completedAt == null }.sortedBy { it.dueAt }
    val pendingReminders = reminderItems.filter { it.status == "待确认" }
    val todayReminders = reminderItems.filter { it.enabled && it.status != "待确认" && it.isToday }
    val futureReminders = reminderItems.filter {
        it.enabled && it.status != "待确认" && !it.isToday && !it.isPast
    }
    // 副标题与展开内容只统计进行中条目；历史/已完成统一进「历史记录」。
    val historyCount = history.total + completedTodos.size
    val subtitle = buildList {
        val activeEvents = todayEvents.size + futureEvents.size
        if (activeEvents > 0) add("日程 $activeEvents 条")
        if (pendingTasks.isNotEmpty()) add("截止 ${pendingTasks.size} 条")
        val activeReminders = pendingReminders.size + todayReminders.size + futureReminders.size
        if (activeReminders > 0) {
            add("提醒 $activeReminders 条" + if (pendingReminders.isNotEmpty()) "（${pendingReminders.size} 待确认）" else "")
        }
        if (activeTodos.isNotEmpty()) add("待办 ${activeTodos.size} 条")
        if (assignments.isNotEmpty()) add("作业 ${assignments.size} 条")
    }.joinToString(" · ").ifEmpty { "没有进行中的日程、截止、提醒或待办" }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("总览", style = MaterialTheme.typography.titleSmall)
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (historyCount > 0) {
                    TextButton(onClick = onOpenHistory) {
                        Text("历史 $historyCount")
                    }
                }
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "收起" else "展开")
                }
            }
            if (expanded) {
                if (events.isEmpty() && tasks.isEmpty() && reminderItems.isEmpty() &&
                    activeTodos.isEmpty() && completedTodos.isEmpty() && assignments.isEmpty()
                ) {
                    Text(
                        "新建后会显示在这里。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OverviewSectionTitle("日程")
                        if (todayEvents.isEmpty() && futureEvents.isEmpty()) {
                            OverviewSectionEmpty("没有今天或未来的日程。")
                        } else {
                            OverviewGroup("今天", todayEvents) { event ->
                                OverviewEventRow(event, eventTime(event)) { onEventEdit(event) }
                            }
                            OverviewGroup("未来", futureEvents) { event ->
                                OverviewEventRow(event, eventTime(event)) { onEventEdit(event) }
                            }
                        }
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        OverviewSectionTitle("截止")
                        if (pendingTasks.isEmpty()) {
                            OverviewSectionEmpty("没有待完成的截止。")
                        } else {
                            OverviewGroup("待完成", pendingTasks) { task ->
                                OverviewTaskRow(
                                    task = task,
                                    timeText = taskTime(task),
                                    completed = false,
                                    onToggle = { onTaskToggle(task) },
                                    onClick = { onTaskEdit(task) }
                                )
                            }
                        }
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        OverviewSectionTitle("提醒")
                        if (pendingReminders.isEmpty() && todayReminders.isEmpty() &&
                            futureReminders.isEmpty()
                        ) {
                            OverviewSectionEmpty("没有进行中的提醒。")
                        } else {
                            OverviewGroup("待确认", pendingReminders, onReminderEdit, onReminderToggle, onReminderComplete, onSnooze, onSkip)
                            OverviewGroup("今天", todayReminders, onReminderEdit, onReminderToggle)
                            OverviewGroup("未来", futureReminders, onReminderEdit, onReminderToggle)
                        }
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        OverviewSectionTitle("待办")
                        if (activeTodos.isEmpty()) {
                            OverviewSectionEmpty("没有待完成的待办。")
                        } else {
                            Text(
                                "待完成",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                            activeTodos.forEach { todo ->
                                TodoOverviewRow(todo = todo, onClick = { onTodoEdit(todo) })
                            }
                        }
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        OverviewSectionTitle("作业")
                        if (assignments.isEmpty()) {
                            OverviewSectionEmpty("没有未完成的作业。")
                        } else {
                            Text(
                                "未完成",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                            assignments.forEach { assignment ->
                                OverviewAssignmentRow(
                                    assignment = assignment,
                                    onClick = { onAssignmentEdit(assignment) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryDialog(
    events: List<CalendarEventEntity>,
    tasks: List<CalendarTaskEntity>,
    reminderItems: List<ReminderOverviewItem>,
    completedTodos: List<TodoEntity>,
    monthLabel: String,
    eventTime: (CalendarEventEntity) -> String,
    taskTime: (CalendarTaskEntity) -> String,
    onEventEdit: (CalendarEventEntity) -> Unit,
    onTaskEdit: (CalendarTaskEntity) -> Unit,
    onTaskToggle: (CalendarTaskEntity) -> Unit,
    onReminderEdit: (Long) -> Unit,
    onReminderToggle: (Long, Boolean) -> Unit,
    onTodoEdit: (TodoEntity) -> Unit,
    onTodoUndo: (Long) -> Unit,
    onTodoClearCompleted: () -> Unit,
    onDismiss: () -> Unit
) {
    val history = historyBuckets(events, tasks, reminderItems)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            shape = MaterialTheme.shapes.large
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("历史记录", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "日程/截止为 $monthLabel，其余按状态展示",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "关闭")
                    }
                }
                if (history.total == 0 && completedTodos.isEmpty()) {
                    Text(
                        "还没有历史或已完成的记录。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 24.dp)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OverviewSectionTitle("日程")
                        if (history.pastEvents.isEmpty()) {
                            OverviewSectionEmpty("没有历史日程。")
                        } else {
                            history.pastEvents.forEach { event ->
                                OverviewEventRow(event, eventTime(event)) { onEventEdit(event) }
                            }
                        }
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        OverviewSectionTitle("截止")
                        if (history.doneTasks.isEmpty()) {
                            OverviewSectionEmpty("没有已完成的截止。")
                        } else {
                            history.doneTasks.forEach { task ->
                                OverviewTaskRow(
                                    task = task,
                                    timeText = taskTime(task),
                                    completed = true,
                                    onToggle = { onTaskToggle(task) },
                                    onClick = { onTaskEdit(task) }
                                )
                            }
                        }
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        OverviewSectionTitle("提醒")
                        if (history.pastReminders.isEmpty() && history.disabledReminders.isEmpty()) {
                            OverviewSectionEmpty("没有历史或已停用的提醒。")
                        } else {
                            OverviewGroup("历史", history.pastReminders, onReminderEdit, onReminderToggle)
                            OverviewGroup("已停用", history.disabledReminders, onReminderEdit, onReminderToggle)
                        }
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        OverviewSectionTitle("待办")
                        if (completedTodos.isEmpty()) {
                            OverviewSectionEmpty("没有已完成的待办。")
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "已完成",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onTodoClearCompleted) {
                                    Text("清空")
                                }
                            }
                            completedTodos.forEach { todo ->
                                TodoOverviewRow(
                                    todo = todo,
                                    completed = true,
                                    onClick = { onTodoEdit(todo) },
                                    onUndo = { onTodoUndo(todo.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewSectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun OverviewSectionEmpty(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun <T> OverviewGroup(
    label: String,
    items: List<T>,
    row: @Composable (T) -> Unit
) {
    if (items.isEmpty()) return
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp)
    )
    items.forEach { row(it) }
}

@Composable
private fun OverviewEventRow(
    event: CalendarEventEntity,
    timeText: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Outlined.Event,
            contentDescription = null,
            tint = Color(0xFF2E7D32),
            modifier = Modifier.size(18.dp)
        )
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(
                event.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                timeText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun OverviewTaskRow(
    task: CalendarTaskEntity,
    timeText: String,
    completed: Boolean,
    onToggle: () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = completed, onCheckedChange = { onToggle() })
        Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
            Text(
                task.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (completed) TextDecoration.LineThrough else null
            )
            Text(
                timeText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TodoOverviewRow(
    todo: TodoEntity,
    completed: Boolean = false,
    onClick: () -> Unit,
    onUndo: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (completed) Icons.Outlined.CheckCircle else Icons.Outlined.Notifications,
            contentDescription = null,
            tint = Color(0xFF00695C),
            modifier = Modifier.size(18.dp)
        )
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(
                todo.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                textDecoration = if (completed) TextDecoration.LineThrough else null
            )
            Text(
                if (completed) {
                    "${TodoNotificationXStrategy(todo)} · 完成于 ${todo.completedAt?.todoCompletedTime() ?: "—"}"
                } else {
                    TodoNotificationXStrategy(todo)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (onUndo != null) {
            TextButton(onClick = onUndo) { Text("撤销") }
        }
    }
}

private fun Long.todoCompletedTime(): String =
    Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("M 月 d 日 HH:mm", Locale.getDefault()))

/** 作业行（日视图「作业」区块）：勾选完成，点击编辑；已过期截止标红。 */
@Composable
private fun AssignmentRow(
    assignment: AssignmentEntity,
    onComplete: () -> Unit,
    onClick: () -> Unit
) {
    val overdue = AssignmentLogic.isOverdue(
        assignment.dueAt, assignment.completedAt, System.currentTimeMillis()
    )
    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = false, onCheckedChange = { onComplete() })
            Column(
                Modifier
                    .weight(1f)
                    .clickable(onClick = onClick)
                    .padding(vertical = 6.dp)
            ) {
                Text(
                    assignment.title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                val coursePrefix = assignment.course?.takeIf { it.isNotBlank() }?.let { "$it · " } ?: ""
                Text(
                    "${coursePrefix}截止 ${AssignmentLogic.formatDue(assignment.dueAt)}" +
                        if (overdue) " · 已过期" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (overdue) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** 已完成作业折叠块：默认收起，可展开撤销完成或删除。 */
@Composable
private fun CompletedAssignmentsBlock(
    completed: List<AssignmentEntity>,
    onUndo: (Long) -> Unit,
    onEdit: (AssignmentEntity) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column {
        TextButton(onClick = { expanded = !expanded }) {
            Text(
                (if (expanded) "收起已完成" else "已完成") + " ${completed.size} 个",
                style = MaterialTheme.typography.labelMedium
            )
        }
        if (expanded) {
            completed.forEach { assignment ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEdit(assignment) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = Color(0xFF00695C),
                        modifier = Modifier.size(18.dp)
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(
                            assignment.title,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            textDecoration = TextDecoration.LineThrough
                        )
                        Text(
                            "截止 ${AssignmentLogic.formatDue(assignment.dueAt)} · 完成于 " +
                                (assignment.completedAt?.todoCompletedTime() ?: "—"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { onUndo(assignment.id) }) { Text("撤销") }
                }
            }
        }
    }
}

/** 作业总览行（总览卡「作业」段）。 */
@Composable
private fun OverviewAssignmentRow(
    assignment: AssignmentEntity,
    onClick: () -> Unit
) {
    val overdue = AssignmentLogic.isOverdue(
        assignment.dueAt, assignment.completedAt, System.currentTimeMillis()
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Outlined.Notifications,
            contentDescription = null,
            tint = Color(0xFF00695C),
            modifier = Modifier.size(18.dp)
        )
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(
                assignment.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Text(
                "截止 ${AssignmentLogic.formatDue(assignment.dueAt)}" +
                    if (overdue) " · 已过期" else "",
                style = MaterialTheme.typography.labelSmall,
                color = if (overdue) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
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
