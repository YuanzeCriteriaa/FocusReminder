package com.example.focusreminder.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import com.example.focusreminder.settings.acceptance.AcceptanceDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
import com.example.focusreminder.core.notification.PageDisplayConfig
import com.example.focusreminder.core.notification.QuietHours
import com.example.focusreminder.core.strongreminder.StrongReminderScheduler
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

    // v2.9.18 分区折叠：已展开分区名集合（不持久化，冷启动/重进全收起；旋转不丢）
    var expandedSections by rememberSaveable { mutableStateOf(emptySet<String>()) }
    fun toggleSection(title: String) {
        expandedSections = if (title in expandedSections) expandedSections - title
        else expandedSections + title
    }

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
                    "将用备份文件替换当前全部监控规则、记账流水、日历内容、统计数据。" +
                        "此操作不可撤销。"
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
            val permissionGranted = listOf(
                state.accessibilityEnabled,
                state.batteryOptimizationIgnored,
                state.notificationPermission,
                state.exactAlarmAllowed,
                state.notificationListenerEnabled
            ).count { it }
            SettingsCard(
                "权限与监控",
                expanded = "权限与监控" in expandedSections,
                onToggle = { toggleSection("权限与监控") },
                summary = "$permissionGranted/5 已开启"
            ) {
                StatusRow(
                    title = "无障碍服务",
                    description = "检测目标应用前台停留并提醒",
                    enabled = state.accessibilityEnabled,
                    onOpen = {
                        runCatching { context.startActivity(MonitorAccessibilityService.settingsIntent()) }
                    }
                )
                HorizontalDivider()
                StatusRow(
                    title = "电池优化",
                    description = "加入白名单，减少后台被冻结",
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
                    description = "日历提醒准点触发",
                    enabled = state.exactAlarmAllowed,
                    onOpen = { openExactAlarmSettings(context) }
                )
                HorizontalDivider()
                StatusRow(
                    title = "通知监听",
                    description = "从支付通知生成记账草稿",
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
                                "识别到金额后创建草稿，确认后记账"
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
            // v2.9.21 页面三态：显示 / 隐藏 / 隐藏·静默（暂停打扰，数据保留）
            PageDisplayCard(
                context,
                expanded = "页面显示" in expandedSections,
                onToggle = { toggleSection("页面显示") }
            )
        }

        item {
            SettingsCard(
                "强拦截",
                expanded = "强拦截" in expandedSections,
                onToggle = { toggleSection("强拦截") }
            ) {
                Text(
                    "达到阈值先通知；宽限后仍停留则显示全屏遮罩，不能滑动关闭，" +
                        "倒计时后自动回桌面。可在规则编辑中改回仅通知。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = { showOverlaySettings = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("遮罩设置") }
            }
        }

        item {
            QuietHoursCard(
                context,
                expanded = "免扰时段" in expandedSections,
                onToggle = { toggleSection("免扰时段") }
            )
        }

        item {
            DailySummaryCard(
                context,
                expanded = "记账每日提醒" in expandedSections,
                onToggle = { toggleSection("记账每日提醒") }
            )
        }

        item {
            // v2.9.14 强提醒：总开关/提前量/四条文案模板/TTS 设置（条目开关与选色在各编辑器）
            // v2.9.18 config 提到卡内容之外：收起时内容不重组，摘要行仍需读总开关
            var config by remember {
                mutableStateOf(com.example.focusreminder.core.strongreminder.StrongReminderConfig.load(context))
            }
            fun save(new: com.example.focusreminder.core.strongreminder.StrongReminderConfig.Config) {
                config = new
                com.example.focusreminder.core.strongreminder.StrongReminderConfig.save(context, new)
            }
            SettingsCard(
                "强提醒",
                expanded = "强提醒" in expandedSections,
                onToggle = { toggleSection("强提醒") },
                summary = if (config.masterEnabled) "已开启" else "已关闭"
            ) {
                Text(
                    "到点弹大卡并语音播报；条目入口在各编辑器与课程详情。" +
                        "免扰时段照常弹出。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("强提醒总开关", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "一键全停通知和播报，条目开关与颜色保留",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = config.masterEnabled,
                        onCheckedChange = { save(config.copy(masterEnabled = it)) }
                    )
                }
                OutlinedTextField(
                    value = config.leadMinutes.toString(),
                    onValueChange = { text ->
                        text.toIntOrNull()?.let { minutes ->
                            save(config.copy(leadMinutes = minutes.coerceIn(0, 120)))
                        }
                    },
                    label = { Text("提前量（分钟，无提醒时刻的条目用）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "到点文案（占位符 {标题}{教室}{分钟}）",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 8.dp)
                )
                OutlinedTextField(
                    value = config.templateCourse,
                    onValueChange = { save(config.copy(templateCourse = it)) },
                    label = { Text("课程") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = config.templateSchedule,
                    onValueChange = { save(config.copy(templateSchedule = it)) },
                    label = { Text("日程") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = config.templateTodo,
                    onValueChange = { save(config.copy(templateTodo = it)) },
                    label = { Text("待办") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = config.templateReminder,
                    onValueChange = { save(config.copy(templateReminder = it)) },
                    label = { Text("提醒") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("语音播报", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "按闹钟音量播报",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = config.ttsEnabled,
                        onCheckedChange = { save(config.copy(ttsEnabled = it)) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("免打扰时播报", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "免扰时段只弹不播",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = config.ttsWhenDnd,
                        onCheckedChange = { save(config.copy(ttsWhenDnd = it)) }
                    )
                }
                OutlinedTextField(
                    value = config.ttsTemplate,
                    onValueChange = { save(config.copy(ttsTemplate = it)) },
                    label = { Text("播报内容（留空 = 读当次卡片文案）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    onClick = {
                        val d = com.example.focusreminder.core.strongreminder.StrongReminderConfig.Config
                        save(
                            config.copy(
                                templateCourse = d.DEFAULT_COURSE,
                                templateSchedule = d.DEFAULT_SCHEDULE,
                                templateTodo = d.DEFAULT_TODO,
                                templateReminder = d.DEFAULT_REMINDER,
                                ttsTemplate = ""
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("恢复默认文案") }
            }
        }

        item {
            CanvasImportCard(
                viewModel,
                expanded = "课程作业导入" in expandedSections,
                onToggle = { toggleSection("课程作业导入") }
            )
        }

        item {
            SettingsCard(
                "数据与备份",
                expanded = "数据与备份" in expandedSections,
                onToggle = { toggleSection("数据与备份") }
            ) {
                Text(
                    "备份包含全部监控规则、记账流水、日历内容、统计数据；" +
                        "附件仅含在 ZIP 中；文件只写入你选择的位置。",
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
                    onClick = {
                        restoreLauncher.launch(
                            arrayOf("application/json", "text/plain", "application/zip")
                        )
                    },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("恢复备份（覆盖当前数据）") }
                Text(
                    "CSV 可直接用 Excel 打开，金额单位为元；附件仅 ZIP 备份包含，" +
                        "仅 JSON 恢复会丢弃缺文件的附件。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            WidgetQuickCard(
                context,
                expanded = "桌面小组件" in expandedSections,
                onToggle = { toggleSection("桌面小组件") }
            )
        }

        item {
            SettingsCard(
                "诊断",
                expanded = "诊断" in expandedSections,
                onToggle = { toggleSection("诊断") }
            ) {
                Text(
                    "专注规则 ${state.focusRuleCount} 条 · 流水 ${state.transactionCount} 笔 · " +
                        "日程 ${state.eventCount} 个 · 截止 ${state.taskCount} 个 · " +
                        "待办 ${state.todoCount} 条",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "版本 ${state.appVersion}",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = viewModel::testNotification,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("发送测试通知") }
                OutlinedButton(
                    onClick = viewModel::createTestDraft,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("生成测试草稿") }
                Text(
                    if (state.pendingDraftCount > 0) "待确认 ${state.pendingDraftCount} 笔" else "暂无草稿",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            // 验收助手入口（v2.9.16）：全屏 Dialog 子页；open 状态记在 item 内即可——
            // Dialog 打开期间本 item 必然在屏（Dialog 遮挡背后内容，无法滚动回收）。
            val showAcceptance = remember { mutableStateOf(false) }
            SettingsCard(
                "验收助手",
                expanded = "验收助手" in expandedSections,
                onToggle = { toggleSection("验收助手") }
            ) {
                Button(
                    onClick = { showAcceptance.value = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("打开") }
                Text(
                    "状态核查 · 验收清单 · 更新自检",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (showAcceptance.value) {
                AcceptanceDialog(onDismiss = { showAcceptance.value = false })
            }
        }

        item {
            SettingsCard(
                "隐私与关于",
                expanded = "隐私与关于" in expandedSections,
                onToggle = { toggleSection("隐私与关于") }
            ) {
                Text(
                    "FocusReminder本地优先：所有数据只存本机，不上传、无需账号。" +
                        "唯一联网功能是「课程作业导入」（访问课程平台 API）。" +
                        "卸载会删除本地数据，请先导出备份。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "FocusReminder ${state.appVersion}",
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
    expanded: Boolean,
    onToggle: () -> Unit,
    summary: String? = null,
    content: @Composable () -> Unit
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "settingsChevron"
    )
    Card(Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.animateContentSize()) {
            // 热区 = 整张收起卡（含边距）：clickable 必须在 padding 之前，贴边可点、波纹到边。
            // 限半径波纹试过被用户否掉（v2.9.18），保持 M3 默认整卡波纹，勿再改小。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(
                        start = 20.dp,
                        top = 20.dp,
                        end = 20.dp,
                        bottom = if (expanded) 10.dp else 20.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (!expanded && summary != null) {
                        Text(
                            summary,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(chevronRotation)
                )
            }
            if (expanded) {
                Column(
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    content()
                }
            }
        }
    }
}

/** 「已开启 23:05–07:00」类摘要用：分钟数 → HH:mm。 */
private fun formatMinuteOfDay(minutes: Int): String =
    String.format(java.util.Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60)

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

/** v2.9.24 临时：拖动实时让位手感 A/B（装机对比后删一，连同设置卡里的切换开关）。 */
private enum class DragYieldMode { SWAP, SPRING }

private fun dragYieldPrefs(context: Context) =
    context.applicationContext.getSharedPreferences("page_display", Context.MODE_PRIVATE)

private fun loadDragYieldMode(context: Context): DragYieldMode =
    if (dragYieldPrefs(context).getString("drag_yield_mode", null) == DragYieldMode.SPRING.name) {
        DragYieldMode.SPRING
    } else {
        DragYieldMode.SWAP
    }

private fun saveDragYieldMode(context: Context, mode: DragYieldMode) {
    dragYieldPrefs(context).edit().putString("drag_yield_mode", mode.name).apply()
}

/**
 * 页面显示（v2.9.21/22）：底栏五页各三态——
 * 显示 / 隐藏（只不显示入口，通知照常）/ 静默（暂停该页通知提醒）。
 * 页名前拖动手柄可调整底栏顺序；设置页不参与（固定最后，防藏了进不去）。
 * v2.9.24：拖动中其他行实时让位，两种手感临时可切（换位=跨槽中点换位；弹簧=偏移随手指 spring 追赶）。
 */
@Composable
private fun PageDisplayCard(
    context: Context,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    var config by remember { mutableStateOf(PageDisplayConfig.load(context)) }
    fun persist(updated: PageDisplayConfig.Config) {
        val calendarWasPaused = config.isDisturbancePaused(PageDisplayConfig.Page.CALENDAR)
        config = updated
        PageDisplayConfig.save(context, updated)
        // 日历页静默态变化：立即 reconcile 强提醒链（静默撤卡停链，恢复续链），不等下次触发。
        if (calendarWasPaused != updated.isDisturbancePaused(PageDisplayConfig.Page.CALENDAR)) {
            val app = context.applicationContext as? FocusBookApplication ?: return
            app.container.appScope.launch {
                StrongReminderScheduler.reconcileAndSchedule(context)
            }
        }
    }
    // v2.9.22 拖动排序；v2.9.24 重做为拖动中实时让位，两种手感（临时 A/B 对比，定稿删一）：
    // 换位=跨相邻槽中点即换位、被让开行 240ms 滑入空槽；弹簧=让开行目标偏移随手指重算、spring 追赶。
    var order by remember(config.order) { mutableStateOf(config.effectiveOrder()) }
    var yieldMode by remember { mutableStateOf(loadDragYieldMode(context)) }
    var dragging by remember { mutableStateOf<PageDisplayConfig.Page?>(null) }
    var dragOffset by remember { mutableStateOf(0f) }
    val rowCenters = remember { mutableMapOf<PageDisplayConfig.Page, Float>() }
    // 槽位中心快照：拖拽期间布局槽位不动（translationY 不影响布局），换位判定全用快照，避免测量滞后抖动
    var slotCenters by remember { mutableStateOf(emptyList<Float>()) }
    // 手指绝对位置（行中心坐标系），两种模式共用；dragOffset = 手指位置 − 当前槽中心
    var pointerY by remember { mutableStateOf(0f) }
    // 让开/落位动画：gen 递增强制重触发，second = 初始视觉偏移（旧位置−新槽位），snap 后滑回 0。
    // Animatable 由父级持有：抓起瞬间要同步读「动画中偏移」并折算进手指锚点，防抓取漂移。
    val rowAnims = remember {
        PageDisplayConfig.Page.entries.associateWith {
            androidx.compose.animation.core.Animatable(0f)
        }
    }
    val settles = remember { mutableStateMapOf<PageDisplayConfig.Page, Pair<Int, Float>>() }
    // 弹簧模式：各让开行目标偏移（拖拽期间逐帧重算，松手清空）
    val springTargets = remember { mutableStateMapOf<PageDisplayConfig.Page, Float>() }
    var settleGen by remember { mutableStateOf(0) }
    val pitch = if (slotCenters.size >= 2) slotCenters[1] - slotCenters[0] else 0f
    fun swapRows(fromSlot: Int, toSlot: Int) {
        val dragged = dragging ?: return
        val displaced = order[toSlot]
        order = order.toMutableList().apply {
            set(fromSlot, displaced)
            set(toSlot, dragged)
        }
        // 被让开行：从旧槽位视觉位置平滑滑到新槽位（初始偏移 = 旧位置−新槽位）
        settleGen += 1
        settles[displaced] = settleGen to (slotCenters[toSlot] - slotCenters[fromSlot])
    }
    // 目标插入位：按「相邻槽中点±迟滞」从当前槽向手指位置推进——换位/弹簧共用同一触发点，
    // 弹簧若按「越过下一行中心」判定会比换位晚半行才让位，观感就是拖了没反应。
    fun targetSlot(cur: Int): Int {
        val hys = pitch * 0.12f
        var t = cur
        var moved = true
        while (moved) {
            moved = false
            if (t > 0 && pointerY < (slotCenters[t - 1] + slotCenters[t]) / 2f - hys) {
                t--
                moved = true
            } else if (t < order.lastIndex &&
                pointerY > (slotCenters[t] + slotCenters[t + 1]) / 2f + hys
            ) {
                t++
                moved = true
            }
        }
        return t
    }
    val mutedCount = PageDisplayConfig.Page.entries.count { config.isDisturbancePaused(it) }
    SettingsCard(
        "页面显示",
        expanded = expanded,
        onToggle = onToggle,
        summary = if (mutedCount > 0) "$mutedCount 个页面已暂停" else "显示与打扰控制"
    ) {
        Text(
            "「隐藏」仅不显示入口，保留通知提醒；「静默」暂停该页通知提醒",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        // v2.9.24 临时对比开关：拖住任一行移动，对比两种让位手感，定稿后连同开关删除
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "拖动让位",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(12.dp))
            SingleChoiceSegmentedButtonRow {
                SegmentedButton(
                    selected = yieldMode == DragYieldMode.SWAP,
                    onClick = {
                        yieldMode = DragYieldMode.SWAP
                        saveDragYieldMode(context, DragYieldMode.SWAP)
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                ) { Text("换位") }
                SegmentedButton(
                    selected = yieldMode == DragYieldMode.SPRING,
                    onClick = {
                        yieldMode = DragYieldMode.SPRING
                        saveDragYieldMode(context, DragYieldMode.SPRING)
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                ) { Text("弹簧") }
            }
        }
        order.forEachIndexed { index, page ->
            // key(page)：换位模式拖拽中 order 实时变化，按 key 复用实例才能保住进行中的手势——
            // 按位置复用会在换位瞬间重建拖拽行的 pointerInput，手势被取消（=松手卡位/滚动穿透）。
            key(page) {
                val isDragging = dragging == page
                PageStateRow(
                    page = page,
                    current = config.stateOf(page),
                    isDragging = isDragging,
                    anim = rowAnims[page]!!,
                    dragOffset = if (isDragging) dragOffset else 0f,
                    settle = settles[page],
                    springTarget = if (dragging != null && yieldMode == DragYieldMode.SPRING) {
                        springTargets[page]
                    } else null,
                    onCenter = { rowCenters[page] = it },
                onDragStart = {
                    // 首展竞态防御（v2.9.28）：rowCenters 靠 onGloballyPositioned 逐行回填，
                    // 冷启动第一次展开后立刻拖，可能只有部分行测到——用半成品快照会算出
                    // 错误 pitch/插入位/位移（行瞬飞、让位乱、手势死掉变滚页）。测量未齐
                    // 就不启动拖动；下一帧回调齐了重抓即正常（rowCenters 收起重开有缓存故无此题）。
                    val startCenter = rowCenters[page]
                    if (startCenter != null && rowCenters.size == order.size) {
                        slotCenters = rowCenters.values.sorted()
                        val pitchNow = if (slotCenters.size >= 2) {
                            slotCenters[1] - slotCenters[0]
                        } else 0f
                        if (pitchNow > 0f) {
                            // 手指锚点=行当前视觉中心（含动画中偏移）；被拖行动画冻结、偏移由
                            // dragOffset 承接，视觉零跳变、跟手零漂移。
                            val anim = rowAnims[page]!!
                            pointerY = startCenter + anim.value
                            dragOffset = pointerY -
                                slotCenters[order.indexOf(page)]
                            dragging = page
                            settles.clear()
                            springTargets.clear()
                        }
                    }
                },
                onDrag = { dy ->
                    val dragged = dragging ?: return@PageStateRow
                    if (slotCenters.isEmpty()) return@PageStateRow
                    pointerY += dy
                    if (yieldMode == DragYieldMode.SWAP) {
                        // 换位模式：跨相邻槽中点即换位（迟滞≈行距12%防抖），一次可连跨多行
                        val hys = pitch * 0.12f
                        var moved = true
                        while (moved) {
                            moved = false
                            val cur = order.indexOf(dragged)
                            if (cur > 0 &&
                                pointerY < (slotCenters[cur - 1] + slotCenters[cur]) / 2f - hys
                            ) {
                                swapRows(cur, cur - 1)
                                moved = true
                            } else if (cur < order.lastIndex &&
                                pointerY > (slotCenters[cur] + slotCenters[cur + 1]) / 2f + hys
                            ) {
                                swapRows(cur, cur + 1)
                                moved = true
                            }
                        }
                        dragOffset = pointerY - slotCenters[order.indexOf(dragged)]
                    } else {
                        // 弹簧模式：布局顺序不动，让开行目标偏移 = ±行距，spring 追赶（连续挤压感）；
                        // 插入位用与换位一致的中点±迟滞判定，触发点两模式统一
                        val cur = order.indexOf(dragged)
                        val insertAt = targetSlot(cur)
                        for ((j, p) in order.withIndex()) {
                            if (p == dragged) continue
                            springTargets[p] = when {
                                insertAt < cur && j >= insertAt && j < cur -> pitch
                                insertAt > cur && j > cur && j <= insertAt -> -pitch
                                else -> 0f
                            }
                        }
                        dragOffset = pointerY - slotCenters[cur]
                    }
                },
                onDragEnd = {
                    val dragged = dragging
                    if (dragged != null && slotCenters.isNotEmpty()) {
                        if (yieldMode == DragYieldMode.SPRING) {
                            val cur = order.indexOf(dragged)
                            val insertAt = targetSlot(cur)
                            if (insertAt != cur) {
                                // 让开行弹簧已在其视觉目标（=新槽位），此刻重排零偏移无缝衔接
                                order = order.filter { it != dragged }.toMutableList()
                                    .apply { add(insertAt, dragged) }
                            }
                        }
                        // 换位模式顺序已实时更新；两种模式都补被拖行残余距离的落位滑动
                        settleGen += 1
                        settles[dragged] =
                            settleGen to (pointerY - slotCenters[order.indexOf(dragged)])
                    }
                    springTargets.clear()
                    dragging = null
                    dragOffset = 0f
                    if (order != config.effectiveOrder()) {
                        persist(config.copy(order = order))
                    }
                },
                onChange = { state ->
                    persist(config.copy(states = config.states + (page to state)))
                }
            )
            }
            if (index != order.lastIndex) HorizontalDivider()
        }
    }
}

@Composable
private fun PageStateRow(
    page: PageDisplayConfig.Page,
    current: PageDisplayConfig.State,
    isDragging: Boolean,
    anim: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    dragOffset: Float,
    settle: Pair<Int, Float>?,
    springTarget: Float?,
    onCenter: (Float) -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onChange: (PageDisplayConfig.State) -> Unit
) {
    // 让开/落位共用父级持有的 Animatable：settle.gen 变化强制重触发（snap 到初始偏移→240ms 滑回 0），
    // 弹簧模式走 springTarget（目标随手指连续重算，spring 追赶）；同一时刻只用其一。
    // 被拖行不叠加 anim（其偏移全部由 dragOffset 承接）——否则抓起时残留动画会让行脱离手指。
    LaunchedEffect(settle?.first) {
        val s = settle
        if (s == null) {
            anim.animateTo(0f)
        } else {
            anim.snapTo(s.second)
            anim.animateTo(
                0f,
                androidx.compose.animation.core.tween(
                    durationMillis = 240,
                    easing = androidx.compose.animation.core.FastOutSlowInEasing
                )
            )
        }
    }
    LaunchedEffect(springTarget) {
        val t = springTarget
        if (t == null) {
            anim.animateTo(0f)
        } else {
            anim.animateTo(
                t,
                androidx.compose.animation.core.spring(
                    dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
                    stiffness = androidx.compose.animation.core.Spring.StiffnessMedium
                )
            )
        }
    }
    val label = when (page) {
        PageDisplayConfig.Page.MONITOR -> "监控"
        PageDisplayConfig.Page.FOCUS -> "专注"
        PageDisplayConfig.Page.BOOKKEEPING -> "记账"
        PageDisplayConfig.Page.CALENDAR -> "日历"
        PageDisplayConfig.Page.STATS -> "统计"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { onCenter(it.positionInParent().y + it.size.height / 2f) }
            .graphicsLayer { translationY = dragOffset + if (isDragging) 0f else anim.value }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Outlined.DragHandle,
            contentDescription = "拖动调整${label}在底栏的位置",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(end = 4.dp)
                .pointerInput(page) {
                    detectDragGestures(
                        onDragStart = { onDragStart() },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            onDrag(dragAmount.y)
                        },
                        onDragEnd = { onDragEnd() },
                        onDragCancel = { onDragEnd() }
                    )
                }
        )
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        SingleChoiceSegmentedButtonRow {
            PageDisplayConfig.State.entries.forEachIndexed { index, state ->
                SegmentedButton(
                    selected = current == state,
                    onClick = { onChange(state) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = PageDisplayConfig.State.entries.size
                    )
                ) {
                    Text(
                        when (state) {
                            PageDisplayConfig.State.NORMAL -> "显示"
                            PageDisplayConfig.State.HIDDEN -> "隐藏"
                            PageDisplayConfig.State.MUTED -> "静默"
                        }
                    )
                }
            }
        }
    }
}

/** 免扰时段设置：时段内到点的提醒类通知顺延到时段结束再发。 */
@Composable
private fun QuietHoursCard(
    context: android.content.Context,
    expanded: Boolean,
    onToggle: () -> Unit
) {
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
    val quietSummary = when {
        !config.enabled -> "已关闭"
        config.startMinutes == config.endMinutes -> "未配置时段"
        else -> "已开启 ${formatMinuteOfDay(config.startMinutes)}–${formatMinuteOfDay(config.endMinutes)}"
    }
    SettingsCard(
        "免扰时段",
        expanded = expanded,
        onToggle = onToggle,
        summary = quietSummary
    ) {
        Text(
            "时段内提醒类通知顺延到时段结束再发；截止与进行中的强拦截不受影响。",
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

/** 课程作业导入（v2.9.8）：从 Canvas 导入未截止作业；v2.9.15 起支持昼间每小时自动导入。 */
@Composable
private fun CanvasImportCard(
    viewModel: SettingsViewModel,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val canvas by viewModel.canvasState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // 「立即测试」触发计数：Worker 异步跑完后分两次刷新状态行
    var testTick by remember { mutableStateOf(0) }
    LaunchedEffect(canvas.message) {
        canvas.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            viewModel.clearCanvasMessage()
        }
    }
    LaunchedEffect(testTick) {
        if (testTick == 0) return@LaunchedEffect
        kotlinx.coroutines.delay(6_000)
        viewModel.refreshCanvasStatus()
        kotlinx.coroutines.delay(8_000)
        viewModel.refreshCanvasStatus()
    }
    // 本地输入态只 seed 一次（配置在 ViewModel 构造时同步加载），改动即经 ViewModel 持久化
    var baseUrl by remember { mutableStateOf(canvas.config.baseUrl) }
    var token by remember { mutableStateOf(canvas.config.token) }
    var showToken by remember { mutableStateOf(false) }

    fun persist(url: String, key: String) {
        viewModel.saveCanvasConfig(canvas.config.copy(baseUrl = url, token = key))
    }

    SettingsCard(
        "课程作业导入",
        expanded = expanded,
        onToggle = onToggle,
        summary = if (canvas.config.token.isNotBlank()) "已配置" else "未配置"
    ) {
        Text(
            "从 Canvas 平台导入未截止作业：截止前常驻提醒、到点弹强提醒、" +
                "日历页可勾选完成。也可开启昼间每小时自动同步。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = baseUrl,
            onValueChange = {
                baseUrl = it
                persist(it, token)
            },
            label = { Text("平台地址") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = token,
            onValueChange = {
                token = it
                persist(baseUrl, it)
            },
            label = { Text("API 密钥（Canvas Access Token）") },
            singleLine = true,
            visualTransformation =
                if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                TextButton(onClick = { showToken = !showToken }) {
                    Text(if (showToken) "隐藏" else "显示")
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "密钥获取：浏览器登录 Canvas → 左侧「账户 → 设置」→ 生成新的访问令牌（New Access Token）。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("每小时自动导入")
                Text(
                    "8:00–23:00 每小时同步一次，夜间跳过；发现新作业时通知，失败连续 3 次才提醒。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = canvas.config.autoEnabled,
                onCheckedChange = {
                    viewModel.saveCanvasConfig(canvas.config.copy(autoEnabled = it))
                }
            )
        }
        if (canvas.config.autoEnabled) {
            TextButton(
                onClick = {
                    com.example.focusreminder.todo.canvas.CanvasAutoImportScheduler.runOnceNow(context)
                    testTick++
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("立即测试一轮") }
        }
        if (canvas.importing) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        Button(
            onClick = viewModel::importCanvasAssignments,
            enabled = !canvas.importing,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (canvas.importing) "正在导入…" else "导入作业")
        }
        canvas.lastImportLabel?.let {
            Text(
                "上次导入：$it",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        canvas.lastAutoLabel?.let {
            Text(
                "上次自动导入：$it",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 每日记账汇总提醒：开关 + 每日时间（默认 21:30），改后立即重排 WorkManager 任务。 */
@Composable
private fun DailySummaryCard(
    context: android.content.Context,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    var config by remember {
        mutableStateOf(DailySummaryConfig.load(context))
    }
    fun persist(updated: DailySummaryConfig.Config) {
        config = updated
        DailySummaryConfig.save(context, updated)
        DailySummaryScheduler.schedule(context, updated)
    }
    SettingsCard(
        "记账每日提醒",
        expanded = expanded,
        onToggle = onToggle,
        summary = if (config.enabled) "已开启 ${formatMinuteOfDay(config.minuteOfDay)}" else "已关闭"
    ) {
        Text(
            "每天定时推送当日记账汇总，点通知可去记账。",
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
 * 预填弹窗）。改动即保存并刷新卡片。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WidgetQuickCard(
    context: Context,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val app = context.applicationContext as? FocusBookApplication ?: return
    val container = app.container
    val scope = rememberCoroutineScope()
    var categories by remember { mutableStateOf<List<BookCategoryEntity>>(emptyList()) }
    var selectedIds by remember { mutableStateOf<List<Long>>(emptyList()) }

    LaunchedEffect(Unit) {
        categories = container.bookkeepingRepository.loadCategories()
            .filter { !it.archived && it.kind == "EXPENSE" && it.parentId == null }
            .sortedBy { it.sortOrder }
        selectedIds = QuickCheckInConfig.load(context).categoryIds
    }

    fun refreshWidget() {
        scope.launch { runCatching { QuickCheckInWidget().updateAll(context) } }
    }

    SettingsCard(
        "桌面小组件",
        expanded = expanded,
        onToggle = onToggle,
        summary = if (selectedIds.isNotEmpty()) "已选 ${selectedIds.size} 分类" else null
    ) {
        Text(
            "桌面添加「快捷打卡」卡（2×2）：点分类按钮直达记账页预填弹窗。",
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
    }
}
