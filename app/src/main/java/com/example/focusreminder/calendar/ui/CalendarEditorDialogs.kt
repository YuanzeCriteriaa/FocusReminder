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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.focusreminder.calendar.data.CalendarEventInput
import com.example.focusreminder.calendar.data.CalendarRepository
import com.example.focusreminder.calendar.data.CalendarTaskInput
import com.example.focusreminder.core.database.CalendarCategoryEntity
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.CalendarTaskEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

@Composable
fun CalendarEventEditorDialog(
    event: CalendarEventEntity?,
    initialDate: LocalDate,
    categories: List<CalendarCategoryEntity>,
    viewModel: CalendarViewModel,
    onDismiss: () -> Unit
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
    var startDate by remember { mutableStateOf(startZoned.toLocalDate().format(DATE_FORMAT)) }
    var startTime by remember { mutableStateOf(startZoned.toLocalTime().format(TIME_FORMAT)) }
    var endDate by remember {
        mutableStateOf(
            if (event?.allDay == true) {
                endZoned.toLocalDate().minusDays(1).format(DATE_FORMAT)
            } else {
                endZoned.toLocalDate().format(DATE_FORMAT)
            }
        )
    }
    var endTime by remember { mutableStateOf(endZoned.toLocalTime().format(TIME_FORMAT)) }
    var location by remember { mutableStateOf(event?.location ?: "") }
    var notes by remember { mutableStateOf(event?.notes ?: "") }
    var categoryId by remember { mutableStateOf(event?.categoryId) }
    var reminderOffset by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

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
                        Switch(checked = allDay, onCheckedChange = { allDay = it })
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = startDate,
                            onValueChange = { startDate = it },
                            label = { Text("开始日期") },
                            placeholder = { Text("yyyy-MM-dd") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        if (!allDay) {
                            OutlinedTextField(
                                value = startTime,
                                onValueChange = { startTime = it },
                                label = { Text("开始时间") },
                                placeholder = { Text("HH:mm") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = endDate,
                            onValueChange = { endDate = it },
                            label = { Text(if (allDay) "结束日期（含）" else "结束日期") },
                            placeholder = { Text("yyyy-MM-dd") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        if (!allDay) {
                            OutlinedTextField(
                                value = endTime,
                                onValueChange = { endTime = it },
                                label = { Text("结束时间") },
                                placeholder = { Text("HH:mm") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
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
                            val startLocalDate = viewModel.parseDate(startDate)
                            val endLocalDate = viewModel.parseDate(endDate)
                            if (startLocalDate == null || endLocalDate == null) {
                                error = "日期格式应为 yyyy-MM-dd"
                                return@Button
                            }

                            val startMillis: Long
                            val endMillis: Long
                            if (allDay) {
                                if (endLocalDate.isBefore(startLocalDate)) {
                                    error = "结束日期不能早于开始日期"
                                    return@Button
                                }
                                startMillis = startLocalDate
                                    .atStartOfDay(zone)
                                    .toInstant()
                                    .toEpochMilli()
                                endMillis = endLocalDate
                                    .plusDays(1)
                                    .atStartOfDay(zone)
                                    .toInstant()
                                    .toEpochMilli()
                            } else {
                                val parsedStart = viewModel.parseDateTime(startDate, startTime)
                                val parsedEnd = viewModel.parseDateTime(endDate, endTime)
                                if (parsedStart == null || parsedEnd == null) {
                                    error = "时间格式应为 HH:mm"
                                    return@Button
                                }
                                if (parsedEnd <= parsedStart) {
                                    error = "结束时间需要晚于开始时间"
                                    return@Button
                                }
                                startMillis = parsedStart
                                endMillis = parsedEnd
                            }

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
                                    reminderOffsetMinutes = reminderOffset
                                )
                            )
                            onDismiss()
                        }
                    ) { Text("保存") }
                }
            }
        }
    }
}

@Composable
fun CalendarTaskEditorDialog(
    task: CalendarTaskEntity?,
    initialDate: LocalDate,
    categories: List<CalendarCategoryEntity>,
    viewModel: CalendarViewModel,
    onDismiss: () -> Unit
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
    var dueDate by remember { mutableStateOf(dueZoned.toLocalDate().format(DATE_FORMAT)) }
    var dueTime by remember { mutableStateOf(dueZoned.toLocalTime().format(TIME_FORMAT)) }
    var priority by remember { mutableStateOf(task?.priority ?: "MEDIUM") }
    var categoryId by remember { mutableStateOf(task?.categoryId) }
    var notes by remember { mutableStateOf(task?.notes ?: "") }
    var completed by remember { mutableStateOf(task?.completedAt != null) }
    var reminderOffset by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(task?.id) {
        if (task != null) {
            reminderOffset = viewModel.reminderOffset(CalendarRepository.ITEM_TASK, task.id)
        }
    }

    if (showDeleteConfirm && task != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除这个任务？") },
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
                        if (task == null) "新建任务" else "编辑任务",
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
                        Switch(checked = allDay, onCheckedChange = { allDay = it })
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = dueDate,
                            onValueChange = { dueDate = it },
                            label = { Text("截止日期") },
                            placeholder = { Text("yyyy-MM-dd") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        if (!allDay) {
                            OutlinedTextField(
                                value = dueTime,
                                onValueChange = { dueTime = it },
                                label = { Text("截止时间") },
                                placeholder = { Text("HH:mm") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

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
                            val dueLocalDate = viewModel.parseDate(dueDate)
                                ?: run {
                                    error = "日期格式应为 yyyy-MM-dd"
                                    return@Button
                                }
                            val dueMillis = if (allDay) {
                                dueLocalDate
                                    .atStartOfDay(zone)
                                    .toInstant()
                                    .toEpochMilli()
                            } else {
                                viewModel.parseDateTime(dueDate, dueTime)
                                    ?: run {
                                        error = "时间格式应为 HH:mm"
                                        return@Button
                                    }
                            }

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
                                    completed = task != null && completed
                                )
                            )
                            onDismiss()
                        }
                    ) { Text("保存") }
                }
            }
        }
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
