package com.example.focusreminder.calendar.ui

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.focusreminder.calendar.data.CalendarEventInput
import com.example.focusreminder.calendar.data.CalendarRepository
import com.example.focusreminder.calendar.data.CalendarTaskInput
import com.example.focusreminder.calendar.data.IcsEngine
import com.example.focusreminder.calendar.data.ScheduleToCalendarLogic
import com.example.focusreminder.core.database.CalendarCategoryEntity
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.CalendarTaskEntity
import com.example.focusreminder.core.database.FocusTimerSessionEntity
import com.example.focusreminder.core.ui.DateTimePickerField
import com.example.focusreminder.focustimer.data.FocusLinkedItem
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

@Composable
fun CalendarEventEditorDialog(
    event: CalendarEventEntity?,
    initialDate: LocalDate,
    categories: List<CalendarCategoryEntity>,
    viewModel: CalendarViewModel,
    onDismiss: () -> Unit,
    onStartFocus: ((FocusLinkedItem) -> Unit)? = null
) {
    val zone = remember { ZoneId.systemDefault() }
    val initialStart = remember(event?.id, initialDate) {
        event?.startAt ?: defaultStartMillis(initialDate, zone)
    }
    val initialEnd = remember(event?.id) {
        event?.endAt ?: (initialStart + 60 * 60_000L)
    }
    val startZoned = remember(event?.id) {
        Instant.ofEpochMilli(initialStart).atZone(zone)
    }
    val endZoned = remember(event?.id) {
        Instant.ofEpochMilli(initialEnd).atZone(zone)
    }

    var title by remember { mutableStateOf(event?.title ?: "") }
    var allDay by remember { mutableStateOf(event?.allDay ?: false) }
    var startMillis by remember { mutableStateOf(initialStart) }
    var endMillis by remember { mutableStateOf(initialEnd) }
    var location by remember { mutableStateOf(event?.location ?: "") }
    var notes by remember { mutableStateOf(event?.notes ?: "") }
    var categoryId by remember { mutableStateOf(event?.categoryId) }
    var reminderOffset by remember { mutableStateOf<Int?>(null) }
    var strongEnabled by remember { mutableStateOf(event?.strongReminderEnabled ?: false) }
    var strongColor by remember { mutableStateOf(event?.strongReminderColor) }
    var error by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var pendingConflicts by remember { mutableStateOf<List<IcsEngine.IcsOccurrence>?>(null) }
    var checkingConflicts by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun doSave() {
        viewModel.saveEvent(
            CalendarEventInput(
                id = event?.id ?: 0L,
                title = title,
                allDay = allDay,
                startAt = startMillis,
                endAt = endMillis,
                location = location,
                notes = notes,
                categoryId = categoryId,
                reminderOffsetMinutes = reminderOffset,
                strongReminderEnabled = strongEnabled,
                strongReminderColor = strongColor ?: ""
            )
        )
        onDismiss()
    }

    LaunchedEffect(event?.id) {
        if (event != null) {
            reminderOffset = viewModel.reminderOffset(CalendarRepository.ITEM_EVENT, event.id)
        }
    }

    if (showDeleteConfirm && event != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除这个日程？") },
            text = { Text("删除后无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteEvent(event.id)
                    showDeleteConfirm = false
                    onDismiss()
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
            }
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.9f),
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp
        ) {
            Column(Modifier.imePadding()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        if (event == null) "新建日程" else "编辑日程",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("标题") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("全天", style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.weight(1f))
                        Switch(
                            checked = allDay,
                            onCheckedChange = { checked ->
                                allDay = checked
                                if (checked) {
                                    val startDate = Instant.ofEpochMilli(startMillis)
                                        .atZone(zone)
                                        .toLocalDate()
                                    val endDate = Instant.ofEpochMilli((endMillis - 1).coerceAtLeast(startMillis))
                                        .atZone(zone)
                                        .toLocalDate()
                                    startMillis = startDate.atStartOfDay(zone)
                                        .toInstant()
                                        .toEpochMilli()
                                    val inclusiveEnd = if (endDate.isBefore(startDate)) {
                                        startDate
                                    } else {
                                        endDate
                                    }
                                    endMillis = inclusiveEnd.plusDays(1)
                                        .atStartOfDay(zone)
                                        .toInstant()
                                        .toEpochMilli()
                                }
                            }
                        )
                    }

                    DateTimePickerField(
                        label = "开始",
                        epochMillis = startMillis,
                        allDay = allDay,
                        onDateTimeChange = { startMillis = it }
                    )

                    DateTimePickerField(
                        label = if (allDay) "结束日期（含）" else "结束",
                        epochMillis = if (allDay) {
                            (endMillis - 1).coerceAtLeast(startMillis)
                        } else {
                            endMillis
                        },
                        allDay = allDay,
                        onDateTimeChange = { value ->
                            endMillis = if (allDay) value + 24L * 60L * 60L * 1000L else value
                        }
                    )

                    ChipSection(
                        label = "分类",
                        categories = categories,
                        selectedId = categoryId,
                        onSelect = { categoryId = it }
                    )

                    Text("提醒", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        REMINDER_OFFSETS.forEach { offset ->
                            FilterChip(
                                selected = reminderOffset == offset,
                                onClick = { reminderOffset = offset },
                                label = { Text(viewModel.reminderLabel(offset)) }
                            )
                        }
                    }

                    // v2.9.14 强提醒：到点弹 Wakeup 式大卡（有提醒时刻用原时刻，无则用全局提前量）
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("强提醒", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "到点弹大卡并语音播报，替代原提醒",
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

                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        label = { Text("地点（可空）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("备注（可空）") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (event != null && onStartFocus != null) {
                        OutlinedButton(
                            onClick = {
                                onStartFocus(
                                    FocusLinkedItem(
                                        type = FocusTimerSessionEntity.LINK_EVENT,
                                        id = event.id,
                                        title = event.title
                                    )
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("去专注") }
                    }

                    error?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (event != null) {
                        TextButton(
                            onClick = { showDeleteConfirm = true },
                            colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                                contentColor = Color(0xFFE53935)
                            )
                        ) { Text("删除") }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("取消") }
                    Button(
                        onClick = {
                            error = null
                            if (title.isBlank()) {
                                error = "请输入标题"
                                return@Button
                            }
                            if (endMillis <= startMillis) {
                                error = if (allDay) {
                                    "结束日期不能早于开始日期"
                                } else {
                                    "结束时间需要晚于开始时间"
                                }
                                return@Button
                            }

                            checkingConflicts = true
                            scope.launch {
                                val conflicts = runCatching {
                                    viewModel.icsConflictsForRange(startMillis, endMillis)
                                }.getOrDefault(emptyList())
                                checkingConflicts = false
                                if (conflicts.isEmpty()) {
                                    doSave()
                                } else {
                                    pendingConflicts = conflicts
                                }
                            }
                        }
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
                doSave()
            },
            onDismiss = { pendingConflicts = null }
        )
    }
}

@Composable
fun CalendarTaskEditorDialog(
    task: CalendarTaskEntity?,
    initialDate: LocalDate,
    categories: List<CalendarCategoryEntity>,
    viewModel: CalendarViewModel,
    onDismiss: () -> Unit,
    onStartFocus: ((FocusLinkedItem) -> Unit)? = null
) {
    val zone = remember { ZoneId.systemDefault() }
    val initialDue = remember(task?.id, initialDate) {
        task?.dueAt ?: initialDate.atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
    }
    val dueZoned = remember(task?.id) {
        Instant.ofEpochMilli(initialDue).atZone(zone)
    }

    var title by remember { mutableStateOf(task?.title ?: "") }
    var allDay by remember { mutableStateOf(task?.allDay ?: false) }
    var dueMillis by remember { mutableStateOf(initialDue) }
    var priority by remember { mutableStateOf(task?.priority ?: "MEDIUM") }
    var categoryId by remember { mutableStateOf(task?.categoryId) }
    var notes by remember { mutableStateOf(task?.notes ?: "") }
    var completed by remember { mutableStateOf(task?.completedAt != null) }
    // 新建默认进常驻汇总；编辑读存量值（v2.9.11 前的旧数据为 false，保持不动）
    var summaryEnabled by remember { mutableStateOf(task?.summaryEnabled ?: true) }
    var reminderOffset by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var pendingConflicts by remember { mutableStateOf<List<IcsEngine.IcsOccurrence>?>(null) }
    var checkingConflicts by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val context = LocalContext.current
    var showSchedule by remember { mutableStateOf(false) }

    fun doSave() {
        viewModel.saveTask(
            CalendarTaskInput(
                id = task?.id ?: 0L,
                title = title,
                allDay = allDay,
                dueAt = dueMillis,
                priority = priority,
                notes = notes,
                categoryId = categoryId,
                reminderOffsetMinutes = reminderOffset,
                completed = task != null && completed,
                summaryEnabled = if (allDay) false else summaryEnabled
            )
        )
        onDismiss()
    }

    LaunchedEffect(task?.id) {
        if (task != null) {
            reminderOffset = viewModel.reminderOffset(CalendarRepository.ITEM_TASK, task.id)
        }
    }

    if (showDeleteConfirm && task != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除这个截止？") },
            text = { Text("删除后无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteTask(task.id)
                    showDeleteConfirm = false
                    onDismiss()
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
            }
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.9f),
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp
        ) {
            Column(Modifier.imePadding()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        if (task == null) "新建截止" else "编辑截止",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("标题") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("全天截止", style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.weight(1f))
                        Switch(
                            checked = allDay,
                            onCheckedChange = { checked ->
                                allDay = checked
                                if (checked) {
                                    val date = Instant.ofEpochMilli(dueMillis)
                                        .atZone(zone)
                                        .toLocalDate()
                                    dueMillis = date.atStartOfDay(zone)
                                        .toInstant()
                                        .toEpochMilli()
                                }
                            }
                        )
                    }

                    DateTimePickerField(
                        label = "截止",
                        epochMillis = dueMillis,
                        allDay = allDay,
                        onDateTimeChange = { dueMillis = it }
                    )

                    Text("优先级", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("HIGH" to "高", "MEDIUM" to "中", "LOW" to "低").forEach { (value, label) ->
                            FilterChip(
                                selected = priority == value,
                                onClick = { priority = value },
                                label = { Text(label) }
                            )
                        }
                    }

                    ChipSection(
                        label = "分类",
                        categories = categories,
                        selectedId = categoryId,
                        onSelect = { categoryId = it }
                    )

                    Text("提醒", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        REMINDER_OFFSETS.forEach { offset ->
                            FilterChip(
                                selected = reminderOffset == offset,
                                onClick = { reminderOffset = offset },
                                label = { Text(viewModel.reminderLabel(offset)) }
                            )
                        }
                    }

                    if (!allDay) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("截止前进入常驻汇总", style = MaterialTheme.typography.bodyLarge)
                            Spacer(Modifier.weight(1f))
                            Switch(
                                checked = summaryEnabled,
                                onCheckedChange = { summaryEnabled = it }
                            )
                        }
                    }

                    if (task != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("已完成", style = MaterialTheme.typography.bodyLarge)
                            Spacer(Modifier.weight(1f))
                            Switch(checked = completed, onCheckedChange = { completed = it })
                        }
                    }

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("备注（可空）") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )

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

                    if (task != null && task.completedAt == null && onStartFocus != null) {
                        OutlinedButton(
                            onClick = {
                                onStartFocus(
                                    FocusLinkedItem(
                                        type = FocusTimerSessionEntity.LINK_TASK,
                                        id = task.id,
                                        title = task.title
                                    )
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("去专注") }
                    }

                    error?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (task != null) {
                        TextButton(
                            onClick = { showDeleteConfirm = true },
                            colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                                contentColor = Color(0xFFE53935)
                            )
                        ) { Text("删除") }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("取消") }
                    Button(
                        onClick = {
                            error = null
                            if (title.isBlank()) {
                                error = "请输入标题"
                                return@Button
                            }
                            val dueAt = dueMillis
                            if (dueAt <= 0L) {
                                error = "请选择截止时间"
                                return@Button
                            }

                            checkingConflicts = true
                            scope.launch {
                                // 截止是时间点：落在忙事件内部才算冲突。
                                val conflicts = runCatching {
                                    viewModel.icsConflictsForInstants(listOf(dueAt))
                                }.getOrDefault(emptyList())
                                checkingConflicts = false
                                if (conflicts.isEmpty()) {
                                    doSave()
                                } else {
                                    pendingConflicts = conflicts
                                }
                            }
                        }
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
                doSave()
            },
            onDismiss = { pendingConflicts = null }
        )
    }

    if (showSchedule) {
        val (defStart, defEnd) = if (allDay) {
            ScheduleToCalendarLogic.tomorrowMorning(LocalDate.now(zone), zone)
        } else {
            ScheduleToCalendarLogic.beforeInstant(dueMillis, System.currentTimeMillis())
        }
        ScheduleToCalendarDialog(
            eventTitle = title.trim(),
            defaultStart = defStart,
            defaultEnd = defEnd,
            onConfirm = { start, end ->
                viewModel.saveEvent(
                    CalendarEventInput(
                        title = title,
                        allDay = false,
                        startAt = start,
                        endAt = end,
                        location = "",
                        notes = notes,
                        categoryId = categoryId,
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

@Composable
private fun ChipSection(
    label: String,
    categories: List<CalendarCategoryEntity>,
    selectedId: Long?,
    onSelect: (Long?) -> Unit
) {
    Text(label, style = MaterialTheme.typography.titleSmall)
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = selectedId == null,
            onClick = { onSelect(null) },
            label = { Text("无分类") }
        )
        categories.forEach { category ->
            FilterChip(
                selected = selectedId == category.id,
                onClick = { onSelect(category.id) },
                label = { Text(category.name) }
            )
        }
    }
}

private fun defaultStartMillis(date: LocalDate, zone: ZoneId): Long {
    val now = ZonedDateTime.now(zone)
    val time = if (date == now.toLocalDate()) {
        val next = now
            .plusMinutes((30 - now.minute % 30).toLong())
            .withSecond(0)
            .withNano(0)
        if (next.toLocalDate() == date) next.toLocalTime() else LocalTime.of(9, 0)
    } else {
        LocalTime.of(9, 0)
    }
    return date.atTime(time).atZone(zone).toInstant().toEpochMilli()
}

private val DATE_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE
private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")
private val REMINDER_OFFSETS = listOf<Int?>(null, 0, 5, 10, 30, 60)
