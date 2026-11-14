package com.example.focusreminder.focus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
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
import com.example.focusreminder.focus.preset.FocusPreset
import com.example.focusreminder.focus.preset.TimetableFocusLink

/**
 * 课表联动（v2.9.7）设置卡：总开关 + 选上课模式预设 + 提前量。
 * 任何改动立即经 onSave 保存并对账重排（FocusViewModel.saveTimetableFocusLink）。
 */
@Composable
fun TimetableFocusLinkCard(
    presets: List<FocusPreset>,
    initial: TimetableFocusLink.Config,
    onSave: (TimetableFocusLink.Config) -> Unit
) {
    var config by remember { mutableStateOf(initial) }
    var showPresetPicker by remember { mutableStateOf(false) }

    fun update(next: TimetableFocusLink.Config) {
        config = next
        onSave(next)
    }

    val presetName = presets.firstOrNull { it.id == config.presetId }?.name

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "课表联动",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "按导入的课表自动开启/结束专注",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = config.enabled,
                    onCheckedChange = { update(config.copy(enabled = it)) }
                )
            }

            if (config.enabled) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showPresetPicker = true }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "上课模式预设",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        presetName ?: "未选择",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (presetName == null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "提前开启",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            update(
                                config.copy(
                                    leadMinutes = (config.leadMinutes - 1)
                                        .coerceAtLeast(TimetableFocusLink.MIN_LEAD_MINUTES)
                                )
                            )
                        },
                        enabled = config.leadMinutes > TimetableFocusLink.MIN_LEAD_MINUTES
                    ) {
                        Text("－")
                    }
                    Text(
                        "${config.leadMinutes} 分钟",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    TextButton(
                        onClick = {
                            update(
                                config.copy(
                                    leadMinutes = (config.leadMinutes + 1)
                                        .coerceAtMost(TimetableFocusLink.MAX_LEAD_MINUTES)
                                )
                            )
                        },
                        enabled = config.leadMinutes < TimetableFocusLink.MAX_LEAD_MINUTES
                    ) {
                        Text("＋")
                    }
                }

                if (presetName == null) {
                    Text(
                        "请先选择一个预设作为上课模式",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }

    if (showPresetPicker) {
        AlertDialog(
            onDismissRequest = { showPresetPicker = false },
            title = { Text("选择上课模式预设") },
            text = {
                Column {
                    if (presets.isEmpty()) {
                        Text(
                            "还没有预设，请先在上方「切换」里创建一个",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    presets.forEach { preset ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    update(config.copy(presetId = preset.id))
                                    showPresetPicker = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = preset.id == config.presetId,
                                onClick = null
                            )
                            Text(
                                if (preset.isDefault) "${preset.name}（默认）" else preset.name,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPresetPicker = false }) {
                    Text("完成")
                }
            }
        )
    }
}
