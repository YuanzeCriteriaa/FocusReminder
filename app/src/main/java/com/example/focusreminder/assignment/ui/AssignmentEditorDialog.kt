package com.example.focusreminder.assignment.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.focusreminder.calendar.data.CalendarEventInput
import com.example.focusreminder.calendar.data.ScheduleToCalendarLogic
import com.example.focusreminder.calendar.ui.ScheduleToCalendarDialog
import com.example.focusreminder.core.database.AssignmentEntity
import com.example.focusreminder.core.ui.DateTimePickerField
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 作业新建/编辑对话框（v2.9.9）：标题、课程（选填）、截止日期时间。
 * 新建默认截止 = 明天 23:59；externalKey（Canvas 导入）的作业也可手工微调。
 * v2.9.13 加「安排到日历」：一键按截止前 1 小时建独立快照日程（课程入备注）。
 */
@Composable
fun AssignmentEditorDialog(
    assignment: AssignmentEntity?,
    onDismiss: () -> Unit,
    onSave: (AssignmentEntity) -> Unit,
    onDelete: ((Long) -> Unit)? = null,
    onScheduleEvent: (CalendarEventInput) -> Unit
) {
    val zone = ZoneId.systemDefault()
    val context = LocalContext.current
    var title by remember { mutableStateOf(assignment?.title.orEmpty()) }
    var course by remember { mutableStateOf(assignment?.course.orEmpty()) }
    val defaultDue = remember {
        assignment?.dueAt ?: LocalDateTime.of(LocalDate.now().plusDays(1), java.time.LocalTime.of(23, 59))
            .atZone(zone).toInstant().toEpochMilli()
    }
    var dueAt by remember { mutableStateOf(defaultDue) }
    var showSchedule by remember { mutableStateOf(false) }
    var scheduleError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (assignment == null) "新建作业" else "编辑作业") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("作业名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = course,
                    onValueChange = { course = it },
                    label = { Text("课程（选填）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                DateTimePickerField(
                    label = "截止时间",
                    epochMillis = dueAt,
                    onDateTimeChange = { dueAt = it }
                )
                Text(
                    "截止前通知栏常驻汇总提醒；到点未完成弹一次强提醒并标记为已过期。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = {
                        if (title.isBlank()) {
                            scheduleError = true
                        } else {
                            scheduleError = false
                            showSchedule = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("安排到日历") }
                if (scheduleError) {
                    Text(
                        "请先填写作业名称",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (title.isNotBlank()) {
                        onSave(
                            (assignment ?: AssignmentEntity(title = title.trim(), dueAt = dueAt)).copy(
                                title = title.trim(),
                                course = course.trim().ifEmpty { null },
                                dueAt = dueAt
                            )
                        )
                        onDismiss()
                    }
                }
            ) { Text("保存") }
        },
        dismissButton = {
            if (onDelete != null && assignment != null) {
                TextButton(onClick = {
                    onDelete(assignment.id)
                    onDismiss()
                }) { Text("删除") }
            } else {
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        }
    )

    if (showSchedule) {
        val (defStart, defEnd) = ScheduleToCalendarLogic.beforeInstant(
            dueAt,
            System.currentTimeMillis()
        )
        ScheduleToCalendarDialog(
            eventTitle = title.trim(),
            defaultStart = defStart,
            defaultEnd = defEnd,
            onConfirm = { start, end ->
                onScheduleEvent(
                    CalendarEventInput(
                        title = title.trim(),
                        allDay = false,
                        startAt = start,
                        endAt = end,
                        location = "",
                        notes = course.trim(),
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
