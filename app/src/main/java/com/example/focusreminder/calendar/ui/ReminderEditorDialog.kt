package com.example.focusreminder.calendar.ui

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.focusreminder.calendar.data.IcsEngine
import com.example.focusreminder.calendar.data.ReminderInput
import com.example.focusreminder.calendar.data.ReminderRules
import com.example.focusreminder.calendar.data.ReminderScheduleCalculator
import com.example.focusreminder.core.database.ReminderItemEntity
import com.example.focusreminder.core.ui.DateTimePickerField
import com.example.focusreminder.core.ui.DurationPickerField
import com.example.focusreminder.core.ui.TimeOfDayPickerDialog
import com.example.focusreminder.core.ui.formatMinuteOfDay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

@Composable
fun ReminderEditorDialog(
    reminder: ReminderItemEntity?,
    initialDate: LocalDate,
    viewModel: CalendarViewModel,
    onDismiss: () -> Unit,
    conflictChecker: (suspend (ReminderInput) -> List<IcsEngine.IcsOccurrence>)? = null
) {
    val zone = remember { ZoneId.systemDefault() }
    val initial = remember(reminder?.id, initialDate) {
        reminder?.let(viewModel::reminderInput) ?: ReminderInput(
            startDate = initialDate,
            endDate = initialDate,
            recurrenceType = ReminderRules.REC_DAILY,
            recurrenceWeekdays = setOf(initialDate.dayOfWeek.value)
        )
    }
    var input by remember { mutableStateOf(initial) }
    var showEndDate by remember { mutableStateOf(initial.endDate != null) }
    var showTimePicker by remember { mutableStateOf(false) }
    var timePickerIndex by remember { mutableStateOf(-1) }
    var error by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var pendingConflicts by remember {
        mutableStateOf<List<IcsEngine.IcsOccurrence>?>(null)
    }
    var checkingConflicts by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun dateFromMillis(millis: Long): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    fun millis(date: LocalDate): Long =
        date.atStartOfDay(zone).toInstant().toEpochMilli()

    if (showDeleteConfirm && reminder != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除这条提醒？") },
            text = { Text("提醒历史和待确认状态也会删除。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteReminder(reminder.id)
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
                .fillMaxHeight(0.93f),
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
                        if (reminder == null) "新建提醒" else "编辑提醒",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "到点会发持续通知；不确认就按延后规则继续。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = input.title,
                        onValueChange = { input = input.copy(title = it) },
                        label = { Text("标题（可空）") },
                        placeholder = { Text("留空显示「提醒」") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = input.notes,
                        onValueChange = { input = input.copy(notes = it) },
                        label = { Text("备注（可空）") },
                        placeholder = { Text("可以写药名、剂量等") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // v2.9.14 强提醒：到点弹 Wakeup 式大卡替代原提醒通知（生命周期照搬本条目设置）
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("强提醒大卡", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "到点弹大卡并语音播报，替代原提醒通知",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = input.strongReminderEnabled,
                            onCheckedChange = { input = input.copy(strongReminderEnabled = it) }
                        )
                    }
                    if (input.strongReminderEnabled) {
                        com.example.focusreminder.core.strongreminder.StrongColorPaletteRow(
                            label = "卡片底色",
                            selectedHex = input.strongReminderColor,
                            onSelect = { input = input.copy(strongReminderColor = it) }
                        )
                    }

                    HorizontalDivider()
                    Text("日期", style = MaterialTheme.typography.titleSmall)
                    ChipRow {
                        FilterChip(
                            selected = input.dateMode == ReminderRules.DATE_SINGLE,
                            onClick = {
                                input = input.copy(
                                    dateMode = ReminderRules.DATE_SINGLE,
                                    endDate = null
                                )
                            },
                            label = { Text("单日") }
                        )
                        FilterChip(
                            selected = input.dateMode == ReminderRules.DATE_RANGE,
                            onClick = {
                                input = input.copy(
                                    dateMode = ReminderRules.DATE_RANGE,
                                    endDate = input.endDate ?: input.startDate
                                )
                                showEndDate = true
                            },
                            label = { Text("日期范围") }
                        )
                        FilterChip(
                            selected = input.dateMode == ReminderRules.DATE_RECURRING,
                            onClick = {
                                input = input.copy(
                                    dateMode = ReminderRules.DATE_RECURRING,
                                    recurrenceType = input.recurrenceType
                                        ?: ReminderRules.REC_DAILY
                                )
                            },
                            label = { Text("重复") }
                        )
                    }

                    when (input.dateMode) {
                        ReminderRules.DATE_SINGLE -> {
                            DateTimePickerField(
                                label = "日期",
                                epochMillis = millis(input.startDate),
                                allDay = true,
                                onDateTimeChange = {
                                    input = input.copy(
                                        startDate = dateFromMillis(it),
                                        endDate = null
                                    )
                                }
                            )
                        }

                        ReminderRules.DATE_RANGE -> {
                            DateTimePickerField(
                                label = "开始日期",
                                epochMillis = millis(input.startDate),
                                allDay = true,
                                onDateTimeChange = {
                                    input = input.copy(startDate = dateFromMillis(it))
                                }
                            )
                            DateTimePickerField(
                                label = "结束日期（含）",
                                epochMillis = millis(input.endDate ?: input.startDate),
                                allDay = true,
                                onDateTimeChange = {
                                    input = input.copy(endDate = dateFromMillis(it))
                                }
                            )
                        }

                        else -> {
                            DateTimePickerField(
                                label = "首次日期",
                                epochMillis = millis(input.startDate),
                                allDay = true,
                                onDateTimeChange = {
                                    input = input.copy(
                                        startDate = dateFromMillis(it),
                                        endDate = if (showEndDate) {
                                            input.endDate ?: dateFromMillis(it).plusDays(30)
                                        } else {
                                            null
                                        }
                                    )
                                }
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("设置结束日期", modifier = Modifier.weight(1f))
                                Switch(
                                    checked = showEndDate,
                                    onCheckedChange = { checked ->
                                        showEndDate = checked
                                        input = input.copy(
                                            endDate = if (checked) {
                                                input.startDate.plusDays(30)
                                            } else {
                                                null
                                            }
                                        )
                                    }
                                )
                            }
                            if (showEndDate) {
                                DateTimePickerField(
                                    label = "结束日期（含）",
                                    epochMillis = millis(input.endDate ?: input.startDate.plusDays(30)),
                                    allDay = true,
                                    onDateTimeChange = {
                                        input = input.copy(endDate = dateFromMillis(it))
                                    }
                                )
                            }
                            Text("重复方式", style = MaterialTheme.typography.bodySmall)
                            ChipRow {
                                listOf(
                                    ReminderRules.REC_DAILY to "每天",
                                    ReminderRules.REC_WEEKLY to "每周",
                                    ReminderRules.REC_EVERY_N_DAYS to "每 N 天",
                                    ReminderRules.REC_EVERY_N_WEEKS to "每 N 周"
                                ).forEach { (value, label) ->
                                    FilterChip(
                                        selected = input.recurrenceType == value,
                                        onClick = {
                                            val weekdays = if (value == ReminderRules.REC_WEEKLY ||
                                                value == ReminderRules.REC_EVERY_N_WEEKS
                                            ) {
                                                input.recurrenceWeekdays.ifEmpty {
                                                    setOf(input.startDate.dayOfWeek.value)
                                                }
                                            } else {
                                                input.recurrenceWeekdays
                                            }
                                            input = input.copy(
                                                recurrenceType = value,
                                                recurrenceWeekdays = weekdays
                                            )
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }
                            if (input.recurrenceType == ReminderRules.REC_WEEKLY ||
                                input.recurrenceType == ReminderRules.REC_EVERY_N_WEEKS
                            ) {
                                Text("选择星期", style = MaterialTheme.typography.bodySmall)
                                ChipRow {
                                    (1..7).forEach { day ->
                                        FilterChip(
                                            selected = day in input.recurrenceWeekdays,
                                            onClick = {
                                                val next = input.recurrenceWeekdays.toMutableSet()
                                                if (!next.add(day)) next.remove(day)
                                                input = input.copy(recurrenceWeekdays = next)
                                            },
                                            label = { Text(ReminderRules.weekdayLabel(day)) }
                                        )
                                    }
                                }
                            }
                            if (input.recurrenceType == ReminderRules.REC_EVERY_N_DAYS ||
                                input.recurrenceType == ReminderRules.REC_EVERY_N_WEEKS
                            ) {
                                NumberStepper(
                                    label = if (input.recurrenceType == ReminderRules.REC_EVERY_N_DAYS) {
                                        "每隔几天"
                                    } else {
                                        "每隔几周"
                                    },
                                    value = input.intervalValue,
                                    min = 1,
                                    max = 30,
                                    onChange = { input = input.copy(intervalValue = it) }
                                )
                            }
                        }
                    }

                    HorizontalDivider()
                    Text("时间计划", style = MaterialTheme.typography.titleSmall)
                    ChipRow {
                        FilterChip(
                            selected = input.timeMode == ReminderRules.TIME_TIMES,
                            onClick = { input = input.copy(timeMode = ReminderRules.TIME_TIMES) },
                            label = { Text("指定时间") }
                        )
                        FilterChip(
                            selected = input.timeMode == ReminderRules.TIME_INTERVAL,
                            onClick = { input = input.copy(timeMode = ReminderRules.TIME_INTERVAL) },
                            label = { Text("间隔提醒") }
                        )
                        FilterChip(
                            selected = input.timeMode == ReminderRules.TIME_DISPLAY_ONLY,
                            onClick = { input = input.copy(timeMode = ReminderRules.TIME_DISPLAY_ONLY) },
                            label = { Text("仅显示") }
                        )
                    }

                    when (input.timeMode) {
                        ReminderRules.TIME_TIMES -> {
                            Text(
                                "最多 5 个时间；点时间可编辑，点「添加时间」新增。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            input.timesOfDay.forEachIndexed { index, minute ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = {
                                            timePickerIndex = index
                                            showTimePicker = true
                                        }
                                    ) { Text(formatMinuteOfDay(minute)) }
                                    Spacer(Modifier.weight(1f))
                                    TextButton(
                                        onClick = {
                                            input = input.copy(
                                                timesOfDay = input.timesOfDay.filterIndexed { i, _ ->
                                                    i != index
                                                }
                                            )
                                        }
                                    ) { Text("移除") }
                                }
                            }
                            if (input.timesOfDay.size < ReminderRules.MAX_TIMES) {
                                TextButton(
                                    onClick = {
                                        timePickerIndex = -1
                                        showTimePicker = true
                                    }
                                ) { Text("＋ 添加时间") }
                            }
                        }

                        ReminderRules.TIME_INTERVAL -> {
                            com.example.focusreminder.core.ui.TimeOfDayField(
                                label = "开始时间",
                                minuteOfDay = input.intervalStartMinute,
                                onTimeChange = {
                                    input = input.copy(intervalStartMinute = it)
                                }
                            )
                            com.example.focusreminder.core.ui.TimeOfDayField(
                                label = "结束时间",
                                minuteOfDay = input.intervalEndMinute,
                                onTimeChange = {
                                    input = input.copy(intervalEndMinute = it)
                                }
                            )
                            DurationPickerField(
                                label = "间隔",
                                valueMillis = input.intervalMinutes * 60_000L,
                                quickOptions = listOf(
                                    15L * 60_000L,
                                    30L * 60_000L,
                                    60L * 60_000L,
                                    120L * 60_000L,
                                    180L * 60_000L,
                                    240L * 60_000L
                                ),
                                maxMillis = 24L * 60L * 60_000L,
                                onChange = {
                                    input = input.copy(
                                        intervalMinutes = (it / 60_000L).toInt()
                                            .coerceIn(5, 24 * 60)
                                    )
                                }
                            )
                        }

                        else -> {
                            Text(
                                "只显示在日历中，不发送通知，也不产生待确认状态。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (input.timeMode != ReminderRules.TIME_DISPLAY_ONLY) {
                        HorizontalDivider()
                        if (input.timeMode == ReminderRules.TIME_TIMES) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("提前提醒", modifier = Modifier.weight(1f))
                                Switch(
                                    checked = input.advanceMinutes > 0,
                                    onCheckedChange = { checked ->
                                        input = input.copy(
                                            advanceMinutes = if (checked) 5 else 0
                                        )
                                    }
                                )
                            }
                            if (input.advanceMinutes > 0) {
                                DurationPickerField(
                                    label = "提前",
                                    valueMillis = input.advanceMinutes * 60_000L,
                                    quickOptions = listOf(
                                        5L * 60_000L,
                                        10L * 60_000L,
                                        15L * 60_000L,
                                        30L * 60_000L,
                                        60L * 60_000L
                                    ),
                                    maxMillis = 24L * 60L * 60_000L,
                                    onChange = {
                                        input = input.copy(
                                            advanceMinutes = (it / 60_000L).toInt()
                                                .coerceAtLeast(1)
                                        )
                                    }
                                )
                            }
                        } else {
                            Text(
                                "间隔模式不额外叠加提前量，避免每段间隔提前响。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        DurationPickerField(
                            label = "延后间隔",
                            valueMillis = input.snoozeMinutes * 60_000L,
                            quickOptions = listOf(
                                5L * 60_000L,
                                10L * 60_000L,
                                15L * 60_000L,
                                30L * 60_000L,
                                60L * 60_000L
                            ),
                            maxMillis = 12L * 60L * 60_000L,
                            onChange = {
                                input = input.copy(
                                    snoozeMinutes = (it / 60_000L).toInt().coerceAtLeast(1)
                                )
                            }
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("无限延后", modifier = Modifier.weight(1f))
                            Switch(
                                checked = input.maxSnooze < 0,
                                onCheckedChange = { unlimited ->
                                    input = input.copy(
                                        maxSnooze = if (unlimited) -1 else 3
                                    )
                                }
                            )
                        }
                        if (input.maxSnooze >= 0) {
                            NumberStepper(
                                label = "最多延后次数",
                                value = input.maxSnooze.coerceAtLeast(1),
                                min = 1,
                                max = 20,
                                onChange = { input = input.copy(maxSnooze = it) }
                            )
                        }

                        Text(
                            "通知为强提醒：不可划掉，进入 APP 后才会结束",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("启用提醒", modifier = Modifier.weight(1f))
                        Switch(
                            checked = input.enabled,
                            onCheckedChange = { input = input.copy(enabled = it) }
                        )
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
                    if (reminder != null) {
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
                            val validation = validate(input)
                            if (validation != null) {
                                error = validation
                                return@Button
                            }
                            val checker = conflictChecker
                            if (checker == null) {
                                viewModel.saveReminder(input)
                                onDismiss()
                            } else {
                                checkingConflicts = true
                                scope.launch {
                                    val conflicts = runCatching {
                                        checker(input)
                                    }.getOrDefault(emptyList())
                                    checkingConflicts = false
                                    if (conflicts.isEmpty()) {
                                        viewModel.saveReminder(input)
                                        onDismiss()
                                    } else {
                                        pendingConflicts = conflicts
                                    }
                                }
                            }
                        }
                    ) { Text(if (checkingConflicts) "检查中…" else "保存") }
                }
            }
        }
    }

    if (showTimePicker) {
        TimeOfDayPickerDialog(
            title = if (timePickerIndex >= 0) "编辑时间" else "添加时间",
            initialMinute = input.timesOfDay.getOrNull(timePickerIndex) ?: 9 * 60,
            onDismiss = { showTimePicker = false },
            onConfirm = { minute ->
                val times = input.timesOfDay.toMutableList()
                if (timePickerIndex in times.indices) {
                    times[timePickerIndex] = minute
                } else {
                    times += minute
                }
                input = input.copy(
                    timesOfDay = times.distinct().sorted().take(ReminderRules.MAX_TIMES)
                )
                showTimePicker = false
            }
        )
    }
    pendingConflicts?.let { conflicts ->
        IcsConflictConfirmDialog(
            conflicts = conflicts,
            onConfirm = {
                pendingConflicts = null
                viewModel.saveReminder(input)
                onDismiss()
            },
            onDismiss = { pendingConflicts = null }
        )
    }
}

private fun validate(input: ReminderInput): String? {
    if (input.dateMode == ReminderRules.DATE_RANGE) {
        val end = input.endDate ?: return "请选择结束日期"
        if (end.isBefore(input.startDate)) return "结束日期不能早于开始日期"
    }
    if (input.dateMode == ReminderRules.DATE_RECURRING) {
        input.endDate?.let {
            if (it.isBefore(input.startDate)) return "结束日期不能早于首次日期"
        }
        if ((input.recurrenceType == ReminderRules.REC_WEEKLY ||
                input.recurrenceType == ReminderRules.REC_EVERY_N_WEEKS) &&
            input.recurrenceWeekdays.isEmpty()
        ) {
            return "请至少选择一个星期"
        }
    }
    when (input.timeMode) {
        ReminderRules.TIME_TIMES -> {
            if (input.timesOfDay.isEmpty()) return "请至少添加一个时间"
            if (input.timesOfDay.size > ReminderRules.MAX_TIMES) return "最多添加 5 个时间"
        }

        ReminderRules.TIME_INTERVAL -> {
            if (input.intervalStartMinute >= input.intervalEndMinute) {
                return "间隔提醒的结束时间需要晚于开始时间"
            }
            if (input.intervalMinutes < 5) return "间隔至少 5 分钟"
        }
    }
    return null
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        content()
    }
}

@Composable
private fun NumberStepper(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f))
        TextButton(
            onClick = { onChange((value - 1).coerceAtLeast(min)) },
            enabled = value > min
        ) { Text("−") }
        Text(
            value.toString(),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        TextButton(
            onClick = { onChange((value + 1).coerceAtMost(max)) },
            enabled = value < max
        ) { Text("＋") }
    }
}
