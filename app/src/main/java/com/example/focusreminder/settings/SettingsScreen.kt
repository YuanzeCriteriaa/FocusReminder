package com.example.focusreminder.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.focusreminder.bookkeeping.notify.DailySummaryConfig
import com.example.focusreminder.bookkeeping.notify.DailySummaryScheduler
import com.example.focusreminder.core.database.BookCategoryEntity
import com.example.focusreminder.core.notification.QuietHours
import com.example.focusreminder.core.ui.TimeOfDayField
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.MonitorAccessibilityService
import com.example.focusreminder.notifications.ui.NotificationRuleViewModel
import com.example.focusreminder.notifications.ui.NotificationRulesDialog
import com.example.focusreminder.widget.QuickCheckInConfig
import com.example.focusreminder.widget.QuickCheckInWidget
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(viewModel: SettingsViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var showRulesDialog by remember { mutableStateOf(false) }
    var showOverlaySettings by remember { mutableStateOf(false) }
    val ruleViewModel: NotificationRuleViewModel = viewModel()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            viewModel.clearMessage()
        }
    }

    val zipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> if (uri != null) viewModel.writeExport(uri) else viewModel.cancelExport() }
    val jsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) viewModel.writeExport(uri) else viewModel.cancelExport() }
    val csvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> if (uri != null) viewModel.writeExport(uri) else viewModel.cancelExport() }
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.setRestoreUri(uri)
            showRestoreConfirm = true
        }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { viewModel.refresh() }

    LaunchedEffect(state.pendingExport) {
        val export = state.pendingExport ?: return@LaunchedEffect
        when (export.mimeType) {
            "application/zip" -> zipLauncher.launch(export.fileName)
            "application/json" -> jsonLauncher.launch(export.fileName)
            "text/csv" -> csvLauncher.launch(export.fileName)
        }
    }

    if (showRestoreConfirm && state.restoreUri != null) {
        AlertDialog(
            onDismissRequest = {
                showRestoreConfirm = false
                viewModel.setRestoreUri(null)
            },
            title = { Text("恢复备份？") },
            text = {
                Text(
                    "将用备份文件替换当前全部专注规则、统计、记账流水、预算、导入批次、" +
                        "日历日程、截止和提醒。此操作不可撤销。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showRestoreConfirm = false
                    viewModel.restoreBackup()
                }) { Text("恢复") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRestoreConfirm = false
                    viewModel.setRestoreUri(null)
                }) { Text("取消") }
            }
        )
    }

    if (showRulesDialog) {
        NotificationRulesDialog(
            viewModel = ruleViewModel,
            onDismiss = { showRulesDialog = false }
        )
    }

    if (showOverlaySettings) {
        FocusOverlaySettingsDialog(
            onDismiss = { showOverlaySettings = false }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("设置", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "权限、备份、诊断与隐私",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (state.busy) {
            item {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }

        item {
            SettingsCard("权限与监控") {
                StatusRow(
                    title = "无障碍服务",
                    description = "用于检测目标应用前台停留并提醒",
                    enabled = state.accessibilityEnabled,
                    onOpen = {
                        runCatching { context.startActivity(MonitorAccessibilityService.settingsIntent()) }
                    }
                )
                HorizontalDivider()
                StatusRow(
                    title = "电池优化",
                    description = "加入白名单可减少后台检测被冻结",
                    enabled = state.batteryOptimizationIgnored,
                    onOpen = { openBatterySettings(context) }
                )
                HorizontalDivider()
                StatusRow(
                    title = "通知权限",
                    description = "专注提醒、每日汇总、日历提醒和草稿通知",
                    enabled = state.notificationPermission,
                    onOpen = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            openNotificationSettings(context)
                        }
                    }
                )
                HorizontalDivider()
                StatusRow(
                    title = "精确闹钟",
                    description = "日历提醒准点触发；关闭时会自动降级",
                    enabled = state.exactAlarmAllowed,
                    onOpen = { openExactAlarmSettings(context) }
                )
                HorizontalDivider()
                StatusRow(
                    title = "通知监听",
                    description = "从微信/支付宝支付通知生成记账草稿",
                    enabled = state.notificationListenerEnabled,
                    onOpen = { openNotificationListenerSettings(context) }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("自动生成记账草稿", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (state.pendingDraftCount > 0) {
                                "待确认 ${state.pendingDraftCount} 笔；确认后才写入流水"
                            } else {
                                "识别到金额才创建草稿，确认后才记账"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.draftCaptureEnabled,
                        onCheckedChange = viewModel::setDraftCaptureEnabled
                    )
                }
                OutlinedButton(
                    onClick = { showRulesDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("管理通知解析规则") }
            }
        }

        item {
            SettingsCard("强拦截") {
                Text(
                    "达到阈值先通知，宽限结束后仍停留在目标应用则显示全屏遮罩；" +
                        "遮罩不能滑动关闭，倒计时后自动回桌面。现有规则默认启用，可在规则编辑中改回仅通知。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = { showOverlaySettings = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("遮罩外观与触发参数") }
            }
        }

        item {
            QuietHoursCard(context)
        }

        item {
            DailySummaryCard(context)
        }

        item {
            SettingsCard("数据与备份") {
                Text(
                    "备份包含专注规则与统计、记账账户/分类/流水/预算/导入批次、" +
                        "日历日程/截止/提醒/代办。文件只写入你选择的位置。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { viewModel.prepareExport(ExportFormat.ZIP) },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("一键导出（JSON + CSV）") }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = { viewModel.prepareExport(ExportFormat.JSON) },
                        enabled = !state.busy,
                        modifier = Modifier.weight(1f)
                    ) { Text("仅 JSON") }
                    TextButton(
                        onClick = { viewModel.prepareExport(ExportFormat.CSV) },
                        enabled = !state.busy,
                        modifier = Modifier.weight(1f)
                    ) { Text("仅流水 CSV") }
                }
                HorizontalDivider()
                OutlinedButton(
                    onClick = { restoreLauncher.launch(arrayOf("application/json", "text/plain")) },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("从 JSON 恢复（覆盖当前数据）") }
                Text(
                    "CSV 使用 UTF-8 BOM，可直接用 Excel 打开；金额单位为元。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            WidgetQuickCard(context)
        }

        item {
            SettingsCard("诊断") {
                Text(
                    "专注规则 ${state.focusRuleCount} 条 · 流水 ${state.transactionCount} 笔 · " +
                        "日程 ${state.eventCount} 个 · 截止 ${state.taskCount} 个 · " +
                        "代办 ${state.todoCount} 条",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "版本 ${state.appVersion}",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = viewModel::testNotification,
                        enabled = !state.busy
                    ) { Text("发送测试通知") }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = viewModel::createTestDraft,
                        enabled = !state.busy,
                        modifier = Modifier.weight(1f)
                    ) { Text("生成测试草稿") }
                    Text(
                        if (state.pendingDraftCount > 0) "待确认 ${state.pendingDraftCount} 笔" else "暂无草稿",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            SettingsCard("隐私与关于") {
                Text(
                    "FocusBook 不申请 INTERNET 权限，不联网、不上传数据、不需要账号。" +
                        "所有规则、流水和日程只保存在本机。卸载应用会删除本地数据，请先导出备份。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "FocusBook ${state.appVersion} · 本地优先",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            content()
        }
    }
}

@Composable
private fun StatusRow(
    title: String,
    description: String,
    enabled: Boolean,
    onOpen: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                description,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            if (enabled) "已开启" else "去开启",
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) Color(0xFF2E7D32) else MaterialTheme.colorScheme.primary
        )
    }
}

private fun openBatterySettings(context: android.content.Context) {
    val request = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}")
    )
    runCatching { context.startActivity(request) }.onFailure {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }
}

private fun openExactAlarmSettings(context: android.content.Context) {
    val intent = Intent(
        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
        Uri.parse("package:${context.packageName}")
    )
    runCatching { context.startActivity(intent) }
}

private fun openNotificationSettings(context: android.content.Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    runCatching { context.startActivity(intent) }
}

private fun openNotificationListenerSettings(context: android.content.Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }
}

/** 免扰时段设置：时段内到点的提醒类通知顺延到时段结束再发。 */
@Composable
private fun QuietHoursCard(context: android.content.Context) {
    var config by remember {
        mutableStateOf(QuietHours.load(context))
    }
    fun persist(updated: QuietHours.Config) {
        config = updated
        QuietHours.save(context, updated)
        // 免扰配置变化后立即按新时段重排已有的提醒类闹钟，不必等下次启动。
        val app = context.applicationContext as? FocusBookApplication ?: return
        app.container.appScope.launch {
            app.container.calendarRepository.rescheduleAll(context)
            app.container.reminderRepository.rescheduleAll()
            app.container.todoRepository.rescheduleAll()
        }
    }
    SettingsCard("免扰时段") {
        Text(
            "时段内到点的提醒类通知（代办、提醒、截止）会顺延到时段结束再发；" +
                "专注遮罩等已在进行的强拦截不受影响。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("启用免扰时段", modifier = Modifier.weight(1f))
            Switch(
                checked = config.enabled,
                onCheckedChange = { persist(config.copy(enabled = it)) }
            )
        }
        if (config.enabled) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TimeOfDayField(
                    label = "开始",
                    minuteOfDay = config.startMinutes,
                    modifier = Modifier.weight(1f),
                    onTimeChange = { persist(config.copy(startMinutes = it)) }
                )
                TimeOfDayField(
                    label = "结束",
                    minuteOfDay = config.endMinutes,
                    modifier = Modifier.weight(1f),
                    onTimeChange = { persist(config.copy(endMinutes = it)) }
                )
            }
            if (config.startMinutes == config.endMinutes) {
                Text(
                    "开始与结束相同视为未配置。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

/** 每日记账汇总提醒：开关 + 每日时间（默认 21:30），改后立即重排 WorkManager 任务。 */
@Composable
private fun DailySummaryCard(context: android.content.Context) {
    var config by remember {
        mutableStateOf(DailySummaryConfig.load(context))
    }
    fun persist(updated: DailySummaryConfig.Config) {
        config = updated
        DailySummaryConfig.save(context, updated)
        DailySummaryScheduler.schedule(context, updated)
    }
    SettingsCard("记账每日提醒") {
        Text(
            "每天在设定时间推送当日记账汇总（支出/收入/预算），点击通知可去记账。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("每日汇总提醒", modifier = Modifier.weight(1f))
            Switch(
                checked = config.enabled,
                onCheckedChange = { persist(config.copy(enabled = it)) }
            )
        }
        if (config.enabled) {
            TimeOfDayField(
                label = "提醒时间",
                minuteOfDay = config.minuteOfDay,
                modifier = Modifier.fillMaxWidth(),
                onTimeChange = { persist(config.copy(minuteOfDay = it)) }
            )
        }
    }
}

/**
 * 桌面小组件卡（B 快捷打卡卡配置）：快捷分类（最多 4 个，点击直达记账页
 * 预填弹窗）+ 「开始专注」按钮指向的预设。改动即保存并刷新卡片。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WidgetQuickCard(context: Context) {
    val app = context.applicationContext as? FocusBookApplication ?: return
    val container = app.container
    val scope = rememberCoroutineScope()
    var categories by remember { mutableStateOf<List<BookCategoryEntity>>(emptyList()) }
    var selectedIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    var selectedPresetId by remember { mutableStateOf("") }
    val presetState by container.focusPresetManager.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        categories = container.bookkeepingRepository.loadCategories()
            .filter { !it.archived && it.kind == "EXPENSE" && it.parentId == null }
            .sortedBy { it.sortOrder }
        container.focusPresetManager.ensureInitialized()
        val config = QuickCheckInConfig.load(context)
        selectedIds = config.categoryIds
        selectedPresetId = config.presetId
    }

    fun refreshWidget() {
        scope.launch { runCatching { QuickCheckInWidget().updateAll(context) } }
    }

    SettingsCard("桌面小组件") {
        Text(
            "桌面添加「快捷打卡」卡（2×2）：点分类按钮直达记账页预填弹窗，" +
                "点「开始专注」按所选预设开启监控（反馈走通知）。长按桌面空白处 → 小组件 → 时账。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            "快捷分类（选 ${QuickCheckInConfig.MAX_CATEGORIES} 个以内，仅支出一级分类）",
            style = MaterialTheme.typography.labelMedium
        )
        if (categories.isEmpty()) {
            Text(
                "暂无可用分类",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { category ->
                    val selected = category.id in selectedIds
                    FilterChip(
                        selected = selected,
                        onClick = {
                            val next = when {
                                selected -> selectedIds - category.id
                                selectedIds.size < QuickCheckInConfig.MAX_CATEGORIES ->
                                    selectedIds + category.id
                                else -> selectedIds
                            }
                            if (next != selectedIds) {
                                selectedIds = next
                                QuickCheckInConfig.saveCategoryIds(context, next)
                                refreshWidget()
                            }
                        },
                        label = { Text(category.name) }
                    )
                }
            }
        }
        Text("「开始专注」使用的预设", style = MaterialTheme.typography.labelMedium)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedPresetId.isEmpty(),
                onClick = {
                    selectedPresetId = ""
                    QuickCheckInConfig.savePresetId(context, "")
                    refreshWidget()
                },
                label = { Text("跟随当前") }
            )
            presetState.presets.forEach { preset ->
                FilterChip(
                    selected = selectedPresetId == preset.id,
                    onClick = {
                        selectedPresetId = preset.id
                        QuickCheckInConfig.savePresetId(context, preset.id)
                        refreshWidget()
                    },
                    label = { Text(preset.name) }
                )
            }
        }
    }
}
