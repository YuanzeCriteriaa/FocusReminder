package com.example.focusreminder.calendar.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.focusreminder.calendar.data.CalendarEventInput
import com.example.focusreminder.calendar.data.IcsEngine
import com.example.focusreminder.calendar.data.ScheduleToCalendarLogic
import com.example.focusreminder.core.database.FocusTimerSessionEntity
import com.example.focusreminder.core.database.TodoEntity
import com.example.focusreminder.core.ui.DateTimePickerField
import com.example.focusreminder.core.ui.IntervalPickerField
import com.example.focusreminder.focustimer.data.FocusLinkedItem
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

/** 间隔滚轮的单位选项，顺序对应 [IntervalPickerField] 的 unitIndex。 */
private val INTERVAL_UNIT_LABELS = listOf("小时", "天")

/** 各单位滚轮的数值上限：小时最多 48（2 天），天最多 30。 */
private val INTERVAL_UNIT_MAX_COUNTS = listOf(48, 30)

/** 常用间隔快捷项，元素为 (数值, 单位下标)。 */
private val INTERVAL_QUICK_OPTIONS = listOf(
    1 to 0, 2 to 0, 6 to 0, 12 to 0,
    1 to 1, 3 to 1, 7 to 1
)

/**
 * 待办编辑器：一次性待办，完成前按策略提醒（间隔 / 时间点 / 时间段）。
 */
@Composable
fun TodoEditorDialog(
    initial: TodoEntity?,
    onDismiss: () -> Unit,
    onSave: (TodoEntity) -> Unit,
    onDelete: ((Long) -> Unit)?,
    conflictChecker: (suspend (TodoEntity) -> List<IcsEngine.IcsOccurrence>)? = null,
    onScheduleEvent: (CalendarEventInput) -> Unit,
    onStartFocus: ((FocusLinkedItem) -> Unit)? = null
) {
    val zone = ZoneId.systemDefault()
    fun defaultStart(): Long {
        initial?.let { return it.startAt }
        // 下一个整点；23:xx 时加 1 小时会跨到次日 00:00。
        val nextHour = java.time.LocalDateTime.now(zone)
            .plusHours(1)
            .truncatedTo(java.time.temporal.ChronoUnit.HOURS)
        return nextHour.atZone(zone).toInstant().toEpochMilli()
    }

    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var strategy by remember {
        mutableStateOf(initial?.strategy ?: TodoEntity.STRATEGY_INTERVAL)
    }
    var startAt by remember { mutableStateOf(defaultStart()) }
    var endAt by remember {
        mutableStateOf(initial?.endAt ?: (defaultStart() + 8 * 60 * 60_000L))
    }
    var intervalCount by remember { mutableStateOf(initial?.intervalCount ?: 1) }
    var intervalUnit by remember {
        mutableStateOf(initial?.intervalUnit ?: TodoEntity.UNIT_HOUR)
    }
    var notifyMode by remember {
        mutableStateOf(initial?.notifyMode ?: TodoEntity.NOTIFY_NORMAL)
    }
    var strongEnabled by remember { mutableStateOf(initial?.strongReminderEnabled ?: false) }
    var strongColor by remember { mutableStateOf(initial?.strongReminderColor) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingConflicts by remember {
        mutableStateOf<List<IcsEngine.IcsOccurrence>?>(null)
    }
    var checkingConflicts by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var showSchedule by remember { mutableStateOf(false) }

    fun buildTodo() = TodoEntity(
        id = initial?.id ?: 0L,
        title = title.trim(),
        notes = notes.trim().ifBlank { null },
        strategy = strategy,
        startAt = startAt,
        endAt = if (strategy == TodoEntity.STRATEGY_WINDOW) endAt else null,
        intervalCount = if (strategy == TodoEntity.STRATEGY_INTERVAL) {
            intervalCount.coerceAtLeast(1)
        } else null,
        intervalUnit = if (strategy == TodoEntity.STRATEGY_INTERVAL) {
            intervalUnit
        } else null,
        notifyMode = notifyMode,
        completedAt = initial?.completedAt,
        enabled = initial?.enabled ?: true,
        createdAt = initial?.createdAt ?: 0L,
        strongReminderEnabled = strongEnabled,
        strongReminderColor = strongColor
    )

    fun doSave(todo: TodoEntity) {
        onSave(todo)
        onDismiss()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxSize(0.92f),
            shape = MaterialTheme.shapes.large,
            tonalElevation = 6.dp
        ) {
            Column(Modifier.fillMaxSize().imePadding()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        if (initial == null) "新建待办" else "编辑待办",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "完成前按所选策略提醒，完成后停止。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("标题") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("备注（可空）") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    HorizontalDivider()
                    Text("提醒策略", style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        FilterChip(
                            selected = strategy == TodoEntity.STRATEGY_INTERVAL,
                            onClick = { strategy = TodoEntity.STRATEGY_INTERVAL },
                            label = { Text("按间隔") }
                        )
                        FilterChip(
                            selected = strategy == TodoEntity.STRATEGY_TIME_POINT,
                            onClick = { strategy = TodoEntity.STRATEGY_TIME_POINT },
                            label = { Text("按时间点") },
                            modifier = Modifier.padding(start = 8.dp)
                        )
                        FilterChip(
                            selected = strategy == TodoEntity.STRATEGY_WINDOW,
                            onClick = { strategy = TodoEntity.STRATEGY_WINDOW },
                            label = { Text("按时间段") },
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }

                    when (strategy) {
                        TodoEntity.STRATEGY_INTERVAL -> {
                            Text(
                                "从起始时间起，每 N 单位提醒一次，直到完成。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            DateTimePickerField(
                                label = "起始时间",
                                epochMillis = startAt,
                                onDateTimeChange = { startAt = it }
                            )
                            IntervalPickerField(
                                label = "间隔",
                                count = intervalCount,
                                unitLabels = INTERVAL_UNIT_LABELS,
                                unitIndex = if (intervalUnit == TodoEntity.UNIT_DAY) 1 else 0,
                                unitMaxCounts = INTERVAL_UNIT_MAX_COUNTS,
                                quickOptions = INTERVAL_QUICK_OPTIONS,
                                onChange = { count, unitIndex ->
                                    intervalCount = count
                                    intervalUnit = if (unitIndex == 1) {
                                        TodoEntity.UNIT_DAY
                                    } else {
                                        TodoEntity.UNIT_HOUR
                                    }
                                }
                            )
                        }
                        TodoEntity.STRATEGY_TIME_POINT -> {
                            Text(
                                "到点提醒一次；错过不再补。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            DateTimePickerField(
                                label = "提醒时间",
                                epochMillis = startAt,
                                onDateTimeChange = { startAt = it }
                            )
                        }
                        else -> {
                            Text(
                                "窗口开始响一次，之后常驻，出窗自动停。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            DateTimePickerField(
                                label = "窗口开始",
                                epochMillis = startAt,
                                onDateTimeChange = { startAt = it }
                            )
                            DateTimePickerField(
                                label = "窗口结束",
                                epochMillis = endAt,
                                onDateTimeChange = { endAt = it }
                            )
                        }
                    }

                    if (strategy != TodoEntity.STRATEGY_WINDOW) {
                        HorizontalDivider()
                        Text("通知方式", style = MaterialTheme.typography.titleSmall)
                        Row {
                            FilterChip(
                                selected = notifyMode == TodoEntity.NOTIFY_NORMAL,
                                onClick = { notifyMode = TodoEntity.NOTIFY_NORMAL },
                                label = { Text("普通通知") }
                            )
                            FilterChip(
                                selected = notifyMode == TodoEntity.NOTIFY_STRONG,
                                onClick = { notifyMode = TodoEntity.NOTIFY_STRONG },
                                label = { Text("强提醒（常驻）") },
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }

                    // v2.9.14 强提醒：到点弹 Wakeup 式大卡替代原待办通知（豁免免扰照弹）
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("强提醒大卡", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "到点弹大卡并语音播报，替代上面的通知方式",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = strongEnabled, onCheckedChange = { strongEnabled = it })
                    }
                    if (strongEnabled) {
                        com.example.focusreminder.core.strongreminder.StrongColorPaletteRow(
                            label = "卡片底色",
                            selectedHex = strongColor,
                            onSelect = { strongColor = it }
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            if (title.isBlank()) {
                                error = "请先填写标题"
                            } else {
                                error = null
                                showSchedule = true
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("安排到日历") }

                    if (initial != null && initial.completedAt == null && onStartFocus != null) {
                        OutlinedButton(
                            onClick = {
                                onStartFocus(
                                    FocusLinkedItem(
                                        type = FocusTimerSessionEntity.LINK_TODO,
                                        id = initial.id,
                                        title = initial.title
                                    )
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("去专注") }
                    }

                    error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (initial != null && onDelete != null) {
                        TextButton(
                            onClick = {
                                onDelete(initial.id)
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("删除", color = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text("取消")
                    }
                    Button(
                        onClick = {
                            when {
                                title.isBlank() -> error = "请填写标题"
                                strategy == TodoEntity.STRATEGY_TIME_POINT &&
                                    startAt <= System.currentTimeMillis() ->
                                    error = "提醒时间已过，请选择将来的时间"
                                strategy == TodoEntity.STRATEGY_WINDOW && endAt <= startAt ->
                                    error = "窗口结束必须晚于开始"
                                strategy == TodoEntity.STRATEGY_WINDOW &&
                                    endAt <= System.currentTimeMillis() ->
                                    error = "窗口结束时间已过"
                                else -> {
                                    val todo = buildTodo()
                                    val checker = conflictChecker
                                    if (checker == null) {
                                        doSave(todo)
                                    } else {
                                        checkingConflicts = true
                                        scope.launch {
                                            val conflicts = runCatching {
                                                checker(todo)
                                            }.getOrDefault(emptyList())
                                            checkingConflicts = false
                                            if (conflicts.isEmpty()) {
                                                doSave(todo)
                                            } else {
                                                pendingConflicts = conflicts
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(if (checkingConflicts) "检查中…" else "保存") }
                }
            }
        }
    }
    pendingConflicts?.let { conflicts ->
        IcsConflictConfirmDialog(
            conflicts = conflicts,
            onConfirm = {
                pendingConflicts = null
                doSave(buildTodo())
            },
            onDismiss = { pendingConflicts = null }
        )
    }

    if (showSchedule) {
        val (defStart, defEnd) = when (strategy) {
            TodoEntity.STRATEGY_TIME_POINT ->
                ScheduleToCalendarLogic.beforeInstant(startAt, System.currentTimeMillis())
            TodoEntity.STRATEGY_WINDOW ->
                ScheduleToCalendarLogic.fullWindow(startAt, endAt)
            else -> ScheduleToCalendarLogic.tomorrowMorning(LocalDate.now(zone), zone)
        }
        ScheduleToCalendarDialog(
            eventTitle = title.trim(),
            defaultStart = defStart,
            defaultEnd = defEnd,
            onConfirm = { start, end ->
                onScheduleEvent(
                    CalendarEventInput(
                        title = title,
                        allDay = false,
                        startAt = start,
                        endAt = end,
                        location = "",
                        notes = notes,
                        categoryId = null,
                        reminderOffsetMinutes = null
                    )
                )
                Toast.makeText(context, "已安排到日历", Toast.LENGTH_SHORT).show()
                showSchedule = false
            },
            onDismiss = { showSchedule = false }
        )
    }
}

/** 日视图"待办"区块的列表行：策略摘要 + 完成按钮，点击卡片进入编辑。 */
@Composable
fun TodoRow(
    todo: TodoEntity,
    onComplete: () -> Unit,
    onToggle: () -> Unit,
    onClick: () -> Unit
) {
    Card(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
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
                    todo.title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Text(
                    TodoNotificationXStrategy(todo),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onToggle) { Text(if (todo.enabled) "停用" else "启用") }
            TextButton(onClick = onComplete) {
                Icon(
                    Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Text(" 完成")
            }
        }
    }
}

internal fun TodoNotificationXStrategy(todo: TodoEntity): String = when (todo.strategy) {
    TodoEntity.STRATEGY_TIME_POINT -> "时间点提醒"
    TodoEntity.STRATEGY_WINDOW -> "时间段常驻"
    else -> {
        val unit = if (todo.intervalUnit == TodoEntity.UNIT_DAY) "天" else "小时"
        "每 ${todo.intervalCount ?: 1} $unit 提醒"
    }
}
