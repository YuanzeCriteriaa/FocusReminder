package com.example.focusreminder.calendar.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.focusreminder.calendar.data.CalendarSearchEngine
import com.example.focusreminder.calendar.data.CalendarSearchFilters
import com.example.focusreminder.calendar.data.CalendarSearchResult
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.CalendarTaskEntity
import com.example.focusreminder.core.database.ReminderItemEntity
import com.example.focusreminder.core.database.TodoEntity
import com.example.focusreminder.core.ui.DateTimePickerField
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.delay

@Composable
fun CalendarSearchDialog(
    viewModel: CalendarViewModel,
    onDismiss: () -> Unit,
    onSelectEvent: (CalendarEventEntity) -> Unit,
    onSelectTask: (CalendarTaskEntity) -> Unit,
    onSelectReminder: (ReminderItemEntity) -> Unit,
    onSelectTodo: (TodoEntity) -> Unit
) {
    val zone = remember { ZoneId.systemDefault() }
    var query by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(CalendarSearchEngine.TYPE_ALL) }
    var status by remember { mutableStateOf(CalendarSearchEngine.STATUS_ALL) }
    var datePreset by remember { mutableStateOf("ALL") }
    var customStart by remember { mutableStateOf(LocalDate.now()) }
    var customEnd by remember { mutableStateOf(LocalDate.now()) }
    var results by remember { mutableStateOf<List<CalendarSearchResult>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    fun rangeStart(): Long? = when (datePreset) {
        "WEEK" -> LocalDate.now()
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .atStartOfDay(zone).toInstant().toEpochMilli()

        "MONTH" -> LocalDate.now().withDayOfMonth(1)
            .atStartOfDay(zone).toInstant().toEpochMilli()

        "CUSTOM" -> customStart.atStartOfDay(zone).toInstant().toEpochMilli()
        else -> null
    }

    fun rangeEnd(): Long? = when (datePreset) {
        "WEEK" -> LocalDate.now()
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .plusWeeks(1)
            .atStartOfDay(zone).toInstant().toEpochMilli()

        "MONTH" -> LocalDate.now().withDayOfMonth(1)
            .plusMonths(1)
            .atStartOfDay(zone).toInstant().toEpochMilli()

        "CUSTOM" -> customEnd.plusDays(1)
            .atStartOfDay(zone).toInstant().toEpochMilli()

        else -> null
    }

    LaunchedEffect(query, type, status, datePreset, customStart, customEnd) {
        loading = true
        delay(200)
        results = viewModel.search(
            CalendarSearchFilters(
                query = query,
                type = type,
                status = status,
                dateStart = rangeStart(),
                dateEnd = rangeEnd()
            )
        )
        loading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.97f)
                .fillMaxHeight(0.94f),
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "搜索",
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }

                Column(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("搜索日程、截止、待办、提醒") },
                        leadingIcon = {
                            Icon(Icons.Outlined.Search, contentDescription = null)
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    FilterRow {
                        listOf(
                            CalendarSearchEngine.TYPE_ALL to "全部",
                            CalendarSearchEngine.TYPE_EVENT to "日程",
                            CalendarSearchEngine.TYPE_TASK to "截止",
                            CalendarSearchEngine.TYPE_REMINDER to "提醒",
                            CalendarSearchEngine.TYPE_TODO to "待办"
                        ).forEach { (value, label) ->
                            FilterChip(
                                selected = type == value,
                                onClick = { type = value },
                                label = { Text(label) }
                            )
                        }
                    }

                    FilterRow {
                        listOf(
                            CalendarSearchEngine.STATUS_ALL to "全部状态",
                            CalendarSearchEngine.STATUS_OPEN to "未完成",
                            CalendarSearchEngine.STATUS_DONE to "已完成",
                            CalendarSearchEngine.STATUS_PENDING to "待确认",
                            CalendarSearchEngine.STATUS_MISSED to "未确认",
                            CalendarSearchEngine.STATUS_SKIPPED to "已跳过",
                            CalendarSearchEngine.STATUS_PLANNED to "计划",
                            CalendarSearchEngine.STATUS_DISABLED to "已停用"
                        ).forEach { (value, label) ->
                            FilterChip(
                                selected = status == value,
                                onClick = { status = value },
                                label = { Text(label) }
                            )
                        }
                    }

                    FilterRow {
                        listOf(
                            "ALL" to "全部日期",
                            "WEEK" to "本周",
                            "MONTH" to "本月",
                            "CUSTOM" to "自定义"
                        ).forEach { (value, label) ->
                            FilterChip(
                                selected = datePreset == value,
                                onClick = { datePreset = value },
                                label = { Text(label) }
                            )
                        }
                    }

                    if (datePreset == "CUSTOM") {
                        DateTimePickerField(
                            label = "起始日期",
                            epochMillis = customStart.atStartOfDay(zone)
                                .toInstant().toEpochMilli(),
                            allDay = true,
                            onDateTimeChange = {
                                customStart = Instant.ofEpochMilli(it).atZone(zone).toLocalDate()
                            }
                        )
                        DateTimePickerField(
                            label = "结束日期（含）",
                            epochMillis = customEnd.atStartOfDay(zone)
                                .toInstant().toEpochMilli(),
                            allDay = true,
                            onDateTimeChange = {
                                customEnd = Instant.ofEpochMilli(it).atZone(zone).toLocalDate()
                            }
                        )
                    }
                }

                HorizontalDivider(Modifier.padding(top = 8.dp))

                if (loading) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                } else {
                    Text(
                        "${results.size} 条结果",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                    )
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            bottom = 16.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (results.isEmpty()) {
                            item {
                                Text(
                                    "没有匹配的日程、截止、待办或提醒。",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                        items(results, key = { "${it.type}-${it.id}" }) { result ->
                            SearchResultRow(
                                result = result,
                                onClick = {
                                    when (result.type) {
                                        CalendarSearchEngine.TYPE_EVENT ->
                                            result.event?.let(onSelectEvent)
                                        CalendarSearchEngine.TYPE_TASK ->
                                            result.task?.let(onSelectTask)
                                        CalendarSearchEngine.TYPE_REMINDER ->
                                            result.reminder?.let(onSelectReminder)
                                        CalendarSearchEngine.TYPE_TODO ->
                                            result.todo?.let(onSelectTodo)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        content()
    }
}

@Composable
private fun SearchResultRow(result: CalendarSearchResult, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val icon = when (result.type) {
                CalendarSearchEngine.TYPE_EVENT -> Icons.Outlined.CalendarMonth
                CalendarSearchEngine.TYPE_TASK -> Icons.Outlined.CheckCircle
                else -> Icons.Outlined.Notifications
            }
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(
                    result.title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    result.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                result.statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
