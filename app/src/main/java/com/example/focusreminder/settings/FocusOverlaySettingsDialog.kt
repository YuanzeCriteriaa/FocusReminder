package com.example.focusreminder.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.focusreminder.MonitorAccessibilityService
import com.example.focusreminder.core.ui.DurationPickerField
import com.example.focusreminder.focus.overlay.FocusOverlayConfig
import com.example.focusreminder.focus.overlay.FocusOverlayConfigStore
import android.widget.Toast
import kotlin.math.roundToInt

@Composable
fun FocusOverlaySettingsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val store = remember { FocusOverlayConfigStore(context) }
    val initial = remember { store.load() }

    var graceSeconds by remember { mutableStateOf(initial.graceSeconds) }
    var countdownSeconds by remember { mutableStateOf(initial.countdownSeconds) }
    var backgroundHex by remember { mutableStateOf(initial.backgroundHex) }
    var backgroundOpacity by remember { mutableStateOf(initial.backgroundOpacity) }
    var cardHex by remember { mutableStateOf(initial.cardHex) }
    var titleHex by remember { mutableStateOf(initial.titleHex) }
    var bodyHex by remember { mutableStateOf(initial.bodyHex) }
    var buttonHex by remember { mutableStateOf(initial.buttonHex) }
    var buttonTextHex by remember { mutableStateOf(initial.buttonTextHex) }
    var defaultTitle by remember { mutableStateOf(initial.defaultTitle) }
    var defaultBody by remember { mutableStateOf(initial.defaultBody) }
    var leaveText by remember { mutableStateOf(initial.leaveText) }
    var delayText by remember { mutableStateOf(initial.delayText) }
    var restText by remember { mutableStateOf(initial.restText) }
    var showDelay by remember { mutableStateOf(initial.showDelayButton) }
    var showRest by remember { mutableStateOf(initial.showRestButton) }
    var vibration by remember { mutableStateOf(initial.vibrationEnabled) }
    var sound by remember { mutableStateOf(initial.soundEnabled) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.92f),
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
                        "强拦截设置",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismiss) { Text("取消") }
                }
                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("触发节奏", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "达到阈值先发通知；宽限结束仍在目标应用才显示遮罩。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    DurationPickerField(
                        label = "宽限时间",
                        valueMillis = graceSeconds * 1000L,
                        quickOptions = listOf(30_000L, 60_000L, 120_000L),
                        quickLabels = listOf("30 秒", "60 秒", "120 秒"),
                        showHours = false,
                        showSeconds = true,
                        maxMillis = 120_000L,
                        onChange = {
                            graceSeconds = (it / 1000L).toInt().coerceIn(30, 120)
                        }
                    )
                    DurationPickerField(
                        label = "遮罩倒计时",
                        valueMillis = countdownSeconds * 1000L,
                        quickOptions = listOf(5_000L, 10_000L, 15_000L, 30_000L, 60_000L),
                        quickLabels = listOf("5 秒", "10 秒", "15 秒", "30 秒", "60 秒"),
                        showHours = false,
                        showSeconds = true,
                        maxMillis = 60_000L,
                        onChange = {
                            countdownSeconds = (it / 1000L).toInt().coerceIn(5, 60)
                        }
                    )
                    OutlinedButton(
                        onClick = {
                            if (!MonitorAccessibilityService.showPreviewOverlay()) {
                                Toast.makeText(
                                    context,
                                    "无障碍服务未连接，无法预览遮罩",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("预览遮罩（使用已保存的外观）") }

                    HorizontalDivider()
                    Text("外观", style = MaterialTheme.typography.titleMedium)
                    OpaquePaletteRow("背景色", backgroundHex) { backgroundHex = it }
                    Text(
                        "遮罩透明度：${backgroundOpacity}%",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Slider(
                        value = backgroundOpacity.toFloat(),
                        onValueChange = { backgroundOpacity = it.roundToInt() },
                        valueRange = 0f..100f,
                        steps = 99
                    )
                    OpaquePaletteRow("卡片色", cardHex) { cardHex = it }
                    OpaquePaletteRow("标题文字色", titleHex) { titleHex = it }
                    OpaquePaletteRow("正文文字色", bodyHex) { bodyHex = it }
                    OpaquePaletteRow("按钮颜色", buttonHex) { buttonHex = it }
                    OpaquePaletteRow("按钮文字色", buttonTextHex) { buttonTextHex = it }

                    HorizontalDivider()
                    Text("默认文案", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "正文支持 {app} 和 {elapsed} 占位符；单条规则可覆盖这些文字。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = defaultTitle,
                        onValueChange = { defaultTitle = it },
                        label = { Text("标题") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = defaultBody,
                        onValueChange = { defaultBody = it },
                        label = { Text("正文") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = leaveText,
                        onValueChange = { leaveText = it },
                        label = { Text("离开按钮文字") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = delayText,
                        onValueChange = { delayText = it },
                        label = { Text("延后按钮文字") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = restText,
                        onValueChange = { restText = it },
                        label = { Text("休息按钮文字") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("显示延后按钮", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "每条规则每 30 分钟最多延后一次，每次 5 分钟",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = showDelay, onCheckedChange = { showDelay = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("显示休息按钮", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "休息时长 1–60 分钟，常用 5/10/20/30/45/60 分钟",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = showRest, onCheckedChange = { showRest = it })
                    }

                    HorizontalDivider()
                    Text("反馈", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("震动", modifier = Modifier.weight(1f))
                        Switch(checked = vibration, onCheckedChange = { vibration = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("提示音", modifier = Modifier.weight(1f))
                        Switch(checked = sound, onCheckedChange = { sound = it })
                    }
                    Text(
                        "遮罩不依赖通知权限；通知被关闭时仍会按时显示。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider()
                Button(
                    onClick = {
                        store.save(
                            FocusOverlayConfig(
                                graceSeconds = graceSeconds,
                                countdownSeconds = countdownSeconds,
                                backgroundHex = backgroundHex,
                                backgroundOpacity = backgroundOpacity,
                                cardHex = cardHex,
                                titleHex = titleHex,
                                bodyHex = bodyHex,
                                buttonHex = buttonHex,
                                buttonTextHex = buttonTextHex,
                                defaultTitle = defaultTitle,
                                defaultBody = defaultBody,
                                leaveText = leaveText,
                                delayText = delayText,
                                restText = restText,
                                showDelayButton = showDelay,
                                showRestButton = showRest,
                                vibrationEnabled = vibration,
                                soundEnabled = sound
                            )
                        )
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) { Text("保存设置") }
            }
        }
    }
}

@Composable
private fun OpaquePaletteRow(
    label: String,
    selectedHex: String,
    onSelect: (String) -> Unit
) {
    Text(label, style = MaterialTheme.typography.titleSmall)
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FocusOverlayConfigStore.PALETTE.forEach { hex ->
            val color = runCatching {
                Color(android.graphics.Color.parseColor(hex))
            }.getOrDefault(Color.Gray)
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(color)
                    .then(
                        if (selectedHex.equals(hex, ignoreCase = true)) {
                            Modifier.border(3.dp, MaterialTheme.colorScheme.primary, CircleShape)
                        } else {
                            Modifier.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        }
                    )
                    .clickable { onSelect(hex) }
            )
        }
    }
}
