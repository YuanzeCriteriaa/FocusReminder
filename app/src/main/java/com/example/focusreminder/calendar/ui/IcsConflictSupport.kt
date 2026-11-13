package com.example.focusreminder.calendar.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.focusreminder.calendar.data.IcsEngine
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val RANGE_TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
private val RANGE_DATE = DateTimeFormatter.ofPattern("M/d", Locale.getDefault())

fun formatIcsRange(occ: IcsEngine.IcsOccurrence, zone: ZoneId): String {
    val start = Instant.ofEpochMilli(occ.startAt).atZone(zone)
    val end = Instant.ofEpochMilli(occ.endAt).atZone(zone)
    if (occ.allDay) {
        return if (start.toLocalDate() == end.toLocalDate().minusDays(1)) {
            "${start.toLocalDate().format(RANGE_DATE)} 全天"
        } else {
            "${start.toLocalDate().format(RANGE_DATE)} – ${end.toLocalDate().minusDays(1).format(RANGE_DATE)} 全天"
        }
    }
    return if (start.toLocalDate() == end.toLocalDate()) {
        "${start.toLocalDate().format(RANGE_DATE)} ${start.format(RANGE_TIME)}–${end.format(RANGE_TIME)}"
    } else {
        "${start.toLocalDate().format(RANGE_DATE)} ${start.format(RANGE_TIME)} – " +
            "${end.toLocalDate().format(RANGE_DATE)} ${end.format(RANGE_TIME)}"
    }
}

/** 保存前发现与 Outlook 事件冲突：列出重叠事件，提示但不阻止（可「仍要保存」）。 */
@Composable
fun IcsConflictConfirmDialog(
    conflicts: List<IcsEngine.IcsOccurrence>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val zone = ZoneId.systemDefault()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("与 Outlook 日程冲突") },
        text = {
            Column {
                Text("该时间与以下 Outlook 事件重叠：")
                Spacer(Modifier.height(8.dp))
                conflicts.take(5).forEach { occ ->
                    Text(
                        "• ${occ.title}（${formatIcsRange(occ, zone)}）",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (conflicts.size > 5) {
                    Text(
                        "…等共 ${conflicts.size} 个事件",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "可以照常保存，保存后在日历第二页会以红色标出重叠。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("仍要保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("返回修改") }
        }
    )
}
