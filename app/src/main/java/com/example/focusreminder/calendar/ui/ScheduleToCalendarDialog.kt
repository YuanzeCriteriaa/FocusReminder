package com.example.focusreminder.calendar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.focusreminder.core.ui.DateTimePickerField

/**
 * 「安排到日历」紧凑选择器（v2.9.12）：把当前编辑中的代办/截止快捷建成一条
 * 独立快照日程（无提醒、不联动），开始/结束时间可改，确认后由调用方落库。
 */
@Composable
fun ScheduleToCalendarDialog(
    eventTitle: String,
    defaultStart: Long,
    defaultEnd: Long,
    onConfirm: (startMillis: Long, endMillis: Long) -> Unit,
    onDismiss: () -> Unit
) {
    var startMillis by remember { mutableStateOf(defaultStart) }
    var endMillis by remember { mutableStateOf(defaultEnd) }
    val valid = endMillis > startMillis

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 6.dp
        ) {
            Column(
                Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "安排到日历",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "将创建日程「$eventTitle」，不含提醒，可随时在日历中修改。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                DateTimePickerField(
                    label = "开始",
                    epochMillis = startMillis,
                    onDateTimeChange = { startMillis = it }
                )
                DateTimePickerField(
                    label = "结束",
                    epochMillis = endMillis,
                    onDateTimeChange = { endMillis = it }
                )

                if (!valid) {
                    Text(
                        "结束时间需要晚于开始时间",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("取消") }
                    Button(
                        onClick = { onConfirm(startMillis, endMillis) },
                        enabled = valid
                    ) { Text("创建") }
                }
            }
        }
    }
}
