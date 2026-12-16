package com.example.focusreminder.focus.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.focusreminder.MonitorAccessibilityService
import com.example.focusreminder.Rule
import com.example.focusreminder.ai.AiAssistantDialog
import com.example.focusreminder.ai.AiContextTab
import com.example.focusreminder.core.ui.DurationPickerDialog
import com.example.focusreminder.core.ui.DurationSpecial
import com.example.focusreminder.focus.preset.TimetableFocusLink
import com.example.focusreminder.ui.ShellNavigation

@Composable
fun FocusScreen(
    viewModel: FocusViewModel = viewModel()
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    var showEditor by remember { mutableStateOf(false) }
    var showPresetDialog by remember { mutableStateOf(false) }
    var showAiDialog by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<Rule?>(null) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { viewModel.refresh() }

    val settingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { viewModel.refresh() }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is FocusEvent.Message -> Toast.makeText(
                    context,
                    event.text,
                    Toast.LENGTH_SHORT
                ).show()

                FocusEvent.RequestNotification -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        viewModel.refresh()
                    }
                }

                FocusEvent.OpenUsageAccess -> settingsLauncher.launch(
                    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                )

                FocusEvent.OpenBatteryOptimization -> {
                    try {
                        settingsLauncher.launch(
                            Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    } catch (_: Exception) {
                        settingsLauncher.launch(
                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        )
                    }
                }

                FocusEvent.OpenAccessibility -> settingsLauncher.launch(
                    MonitorAccessibilityService.settingsIntent()
                )
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text("监控", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "监控目标应用，超时提醒休息",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    androidx.compose.material3.IconButton(onClick = { showAiDialog = true }) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = "生活参谋")
                    }
                }
            }

            item {
                MonitorStatusCard(
                    state = state,
                    onStart = viewModel::startMonitoring,
                    onStop = viewModel::stopMonitoring,
                    onPause = viewModel::pause,
                    onResume = viewModel::resume,
                    onOpenUsage = {
                        settingsLauncher.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                    },
                    onOpenNotification = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onOpenBattery = {
                        try {
                            settingsLauncher.launch(
                                Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        } catch (_: Exception) {
                            settingsLauncher.launch(
                                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                            )
                        }
                    },
                    onOpenAccessibility = {
                        settingsLauncher.launch(MonitorAccessibilityService.settingsIntent())
                    },
                    formatClock = viewModel::formatClock,
                    heartbeatAge = viewModel.heartbeatAge()
                )
            }

            item {
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "当前预设",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                state.activePresetName.ifBlank { "默认" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                if (state.activeUntil > 0L) {
                                    "限时启用 · ${state.rules.size} 条规则"
                                } else {
                                    "长期启用 · ${state.rules.size} 条规则"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { showPresetDialog = true }) {
                            Text("切换")
                        }
                    }
                }
            }

            item {
                TimetableFocusLinkCard(
                    presets = state.presets,
                    initial = TimetableFocusLink.load(context),
                    onSave = viewModel::saveTimetableFocusLink
                )
            }

            if (state.migrationError) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Column(
                            Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "旧规则迁移出现问题",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                "原数据已备份；如规则缺失，请从旧备份找回。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            } else if (state.duplicateCount > 0) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    ) {
                        Column(
                            Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "已合并 ${state.duplicateCount} 条重复规则",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                "同一应用只保留一条规则，原数据已备份。",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "提醒规则",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            if (!state.usageAccess) {
                                Toast.makeText(
                                    context,
                                    "请先授予「使用情况访问」权限",
                                    Toast.LENGTH_SHORT
                                ).show()
                                settingsLauncher.launch(
                                    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                )
                            } else {
                                editingRule = null
                                showEditor = true
                            }
                        }
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null)
                        Text("添加")
                    }
                }
            }

            if (state.rules.isEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("还没有提醒规则", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "点右下角「添加规则」，选择应用并设置停留时长。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(state.rules, key = { it.id }) { rule ->
                    RuleCard(
                        rule = rule,
                        progress = viewModel.progressOf(rule),
                        elapsedText = viewModel.formatDuration(viewModel.elapsedOf(rule)),
                        thresholdText = viewModel.formatDuration(rule.thresholdMillis),
                        onEnabledChange = { enabled -> viewModel.setRuleEnabled(rule, enabled) },
                        onEdit = {
                            editingRule = rule
                            showEditor = true
                        },
                        onDelete = { viewModel.deleteRule(rule) }
                    )
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = {
                if (!state.usageAccess) {
                    Toast.makeText(context, "请先授予「使用情况访问」权限", Toast.LENGTH_SHORT)
                        .show()
                    settingsLauncher.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                } else {
                    editingRule = null
                    showEditor = true
                }
            },
            icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
            text = { Text("添加规则") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        )
    }

    if (showPresetDialog) {
        PresetSwitchDialog(
            presets = state.presets,
            activePresetId = state.activePresetId,
            defaultPresetId = state.defaultPresetId,
            activeUntil = state.activeUntil,
            onSwitch = viewModel::switchPreset,
            onCreate = viewModel::createPreset,
            onRename = viewModel::renamePreset,
            onDelete = viewModel::deletePreset,
            onDismiss = { showPresetDialog = false }
        )
    }

    if (showEditor) {
        RuleEditorDialog(
            initial = editingRule,
            onDismiss = { showEditor = false },
            onSave = { rule ->
                viewModel.saveRule(rule)
                showEditor = false
            }
        )
    }

    if (showAiDialog) {
        AiAssistantDialog(
            activeTab = AiContextTab.MONITOR,
            onDismiss = { showAiDialog = false },
            onNavigateRoute = { route -> ShellNavigation.request(route) }
        )
    }
}

@Composable
private fun MonitorStatusCard(
    state: FocusUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onPause: (Int?) -> Unit,
    onResume: () -> Unit,
    onOpenUsage: () -> Unit,
    onOpenNotification: () -> Unit,
    onOpenBattery: () -> Unit,
    onOpenAccessibility: () -> Unit,
    formatClock: (Long) -> String,
    heartbeatAge: Long
) {
    var showPausePicker by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "监控状态",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                StatusPill(
                    text = when {
                        !state.monitorEnabled -> "已停止"
                        state.paused -> "已暂停"
                        else -> "运行中"
                    },
                    color = when {
                        !state.monitorEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
                        state.paused -> Color(0xFFF9A825)
                        else -> Color(0xFF2E7D32)
                    }
                )
            }

            val heartbeatText = when {
                heartbeatAge < 0 -> "检测心跳：--（尚未检测）"
                heartbeatAge < 15_000 -> "检测心跳：🟢 正常（${heartbeatAge / 1000} 秒前）"
                heartbeatAge < 70_000 -> "检测心跳：🟡 缓慢（${heartbeatAge / 1000} 秒前）"
                else -> "检测心跳：🔴 已冻结（${heartbeatAge / 1000} 秒前）"
            }
            Text(
                heartbeatText,
                style = MaterialTheme.typography.bodySmall,
                color = when {
                    heartbeatAge < 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                    heartbeatAge < 15_000 -> Color(0xFF2E7D32)
                    heartbeatAge < 70_000 -> Color(0xFFF9A825)
                    else -> Color(0xFFE53935)
                }
            )

            if (state.pausedUntil > state.now) {
                Text(
                    "已暂停至 ${formatClock(state.pausedUntil)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFF9A825)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!state.monitorEnabled) {
                    Button(onClick = onStart) {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                        Text("开始监控")
                    }
                } else {
                    OutlinedButton(onClick = onStop) {
                        Icon(Icons.Outlined.Stop, contentDescription = null)
                        Text("停止")
                    }
                    if (state.paused) {
                        Button(onClick = onResume) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                            Text("恢复")
                        }
                    } else {
                        OutlinedButton(onClick = { showPausePicker = true }) {
                            Icon(Icons.Outlined.Pause, contentDescription = null)
                            Text("暂停")
                        }
                    }
                }
            }

            if (showPausePicker) {
                DurationPickerDialog(
                    title = "暂停监控",
                    initialMillis = 30L * 60L * 1000L,
                    quickOptions = listOf(
                        30L * 60L * 1000L,
                        60L * 60L * 1000L
                    ),
                    showSeconds = false,
                    maxMillis = 24L * 60L * 60L * 1000L,
                    specialOptions = listOf(DurationSpecial("到明天", "tomorrow")),
                    onDismiss = { showPausePicker = false },
                    onConfirm = { millis ->
                        onPause((millis / 60_000L).toInt().coerceAtLeast(1))
                        showPausePicker = false
                    },
                    onSpecial = {
                        onPause(null)
                        showPausePicker = false
                    }
                )
            }

            HorizontalDivider()

            if (!state.notificationPermission) {
                PermissionRow("通知权限", "未授予", onOpenNotification)
            }
            if (!state.batteryOptimized) {
                PermissionRow("忽略电池优化", "未允许", onOpenBattery)
            }
            if (!state.usageAccess) {
                PermissionRow("使用情况访问", "未授予", onOpenUsage)
            }
            if (!state.accessibilityEnabled) {
                PermissionRow("无障碍服务", "未开启", onOpenAccessibility)
            } else if (!state.accessibilityRunning) {
                PermissionRow("无障碍服务", "已开启但未运行", onOpenAccessibility)
            }

            if (state.notificationPermission &&
                state.batteryOptimized &&
                state.usageAccess &&
                state.accessibilityEnabled &&
                state.accessibilityRunning
            ) {
                Text(
                    "权限已就绪",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF2E7D32)
                )
            }
        }
    }
}

@Composable
private fun StatusPill(text: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 8.dp)
    ) {
        Box(
            Modifier
                .size(8.dp)
                .background(color, CircleShape)
        )
        Spacer(Modifier.size(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
private fun PermissionRow(label: String, status: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                status,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        TextButton(onClick = onClick) { Text("去开启") }
    }
}

@Composable
private fun RuleCard(
    rule: Rule,
    progress: Float,
    elapsedText: String,
    thresholdText: String,
    onEnabledChange: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var confirmDelete by remember { mutableStateOf(false) }
    val exceeded = progress >= 1f

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        rule.appLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        rule.packageName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(checked = rule.enabled, onCheckedChange = onEnabledChange)
            }

            Text(
                "停留 $thresholdText 后提醒",
                style = MaterialTheme.typography.bodyMedium
            )
            if (rule.message.isNotBlank()) {
                Text(
                    rule.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = if (exceeded) Color(0xFFE53935) else Color(0xFF2E7D32),
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )

            Text(
                if (exceeded) "已超阈值（$thresholdText）· 提醒中"
                else "累计 $elapsedText / $thresholdText",
                style = MaterialTheme.typography.bodySmall,
                color = if (exceeded) Color(0xFFE53935)
                else MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!rule.enabled) {
                Text(
                    "已停用",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onEdit) {
                    Icon(Icons.Outlined.Edit, contentDescription = null)
                    Text("编辑")
                }
                TextButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Outlined.Delete, contentDescription = null)
                    Text("删除")
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除规则") },
            text = { Text("删除「${rule.appLabel}」的提醒规则？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    }
                ) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("取消") }
            }
        )
    }
}
