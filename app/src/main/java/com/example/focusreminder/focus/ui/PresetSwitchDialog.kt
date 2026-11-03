package com.example.focusreminder.focus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.window.DialogProperties
import com.example.focusreminder.focus.preset.FocusPreset
import com.example.focusreminder.core.ui.DurationPickerDialog
import com.example.focusreminder.core.ui.DurationSpecial
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun PresetSwitchDialog(
    presets: List<FocusPreset>,
    activePresetId: String,
    defaultPresetId: String,
    activeUntil: Long,
    onSwitch: (String, Long) -> Unit,
    onCreate: (String, Boolean) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var actionPreset by remember { mutableStateOf<FocusPreset?>(null) }
    var durationPreset by remember { mutableStateOf<FocusPreset?>(null) }
    var nameRequest by remember { mutableStateOf<NameRequest?>(null) }
    var deleteTarget by remember { mutableStateOf<FocusPreset?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, top = 16.dp, end = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "提醒预设",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
                HorizontalDivider()

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        Text(
                            "预设保存整套规则与应用集合。限时预设到期后固定回到默认预设；切换时保留已累计的停留时间。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    items(presets, key = { it.id }) { preset ->
                        val isActive = preset.id == activePresetId
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { actionPreset = preset }
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        preset.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (preset.isDefault) {
                                        Text(
                                            "默认",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isActive) {
                                        Text(
                                            "  当前",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Text(
                                    buildString {
                                        append("${preset.rules.size} 条规则")
                                        if (isActive && activeUntil > 0L) {
                                            append(" · 限时到 ${formatUntil(activeUntil)}")
                                        } else if (isActive) {
                                            append(" · 长期启用")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { nameRequest = NameRequest(null, "", false, false) },
                        modifier = Modifier.weight(1f)
                    ) { Text("新建空白") }
                    Button(
                        onClick = { nameRequest = NameRequest(null, "", true, false) },
                        modifier = Modifier.weight(1f)
                    ) { Text("复制当前") }
                }
            }
        }
    }

    actionPreset?.let { preset ->
        val isActive = preset.id == activePresetId
        AlertDialog(
            onDismissRequest = { actionPreset = null },
            title = { Text(preset.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (!preset.isDefault) {
                        TextButton(
                            onClick = {
                                onSwitch(preset.id, 0L)
                                actionPreset = null
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("一直启用") }
                        TextButton(
                            onClick = {
                                actionPreset = null
                                durationPreset = preset
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("限时启用…") }
                    } else {
                        TextButton(
                            onClick = {
                                onSwitch(defaultPresetId, 0L)
                                actionPreset = null
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("切换到默认（长期）") }
                    }
                    if (isActive && activeUntil > 0L) {
                        TextButton(
                            onClick = {
                                onSwitch(defaultPresetId, 0L)
                                actionPreset = null
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("结束限时，恢复默认") }
                    }
                    HorizontalDivider()
                    TextButton(
                        onClick = {
                            nameRequest = NameRequest(preset.id, preset.name, false, true)
                            actionPreset = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("重命名") }
                    if (!preset.isDefault && !isActive) {
                        TextButton(
                            onClick = {
                                deleteTarget = preset
                                actionPreset = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("删除预设") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { actionPreset = null }) { Text("取消") }
            }
        )
    }

    durationPreset?.let { preset ->
        DurationPickerDialog(
            title = "启用「${preset.name}」",
            initialMillis = 60L * 60L * 1000L,
            quickOptions = listOf(
                30L * 60L * 1000L,
                60L * 60L * 1000L,
                120L * 60L * 1000L
            ),
            showSeconds = false,
            maxMillis = 24L * 60L * 60L * 1000L,
            specialOptions = listOf(
                DurationSpecial("到明天", "tomorrow"),
                DurationSpecial("一直", "forever")
            ),
            onDismiss = { durationPreset = null },
            onConfirm = { millis ->
                onSwitch(preset.id, millis)
                durationPreset = null
                onDismiss()
            },
            onSpecial = { key ->
                val duration = if (key == "forever") {
                    0L
                } else {
                    val until = LocalDate.now()
                        .plusDays(1)
                        .atStartOfDay(ZoneId.systemDefault())
                        .toInstant()
                        .toEpochMilli()
                    (until - System.currentTimeMillis()).coerceAtLeast(0L)
                }
                onSwitch(preset.id, duration)
                durationPreset = null
                onDismiss()
            }
        )
    }

    nameRequest?.let { request ->
        var text by remember(request) { mutableStateOf(request.initial) }
        AlertDialog(
            onDismissRequest = { nameRequest = null },
            title = {
                Text(
                    when {
                        request.rename -> "重命名预设"
                        request.copyCurrent -> "复制当前预设"
                        else -> "新建空白预设"
                    }
                )
            },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("预设名称") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = text.trim().ifBlank { "新预设" }
                    if (request.rename) {
                        request.presetId?.let { onRename(it, name) }
                    } else {
                        onCreate(name, request.copyCurrent)
                    }
                    nameRequest = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { nameRequest = null }) { Text("取消") }
            }
        )
    }

    deleteTarget?.let { preset ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除预设「${preset.name}」？") },
            text = { Text("只删除预设快照，不影响当前已生效的规则。") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(preset.id)
                    deleteTarget = null
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            }
        )
    }
}

private data class NameRequest(
    val presetId: String?,
    val initial: String,
    val copyCurrent: Boolean,
    val rename: Boolean
)

private fun formatUntil(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("M/d HH:mm", Locale.getDefault()))
