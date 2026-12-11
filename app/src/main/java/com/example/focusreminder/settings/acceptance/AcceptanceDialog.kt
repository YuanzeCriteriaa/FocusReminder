package com.example.focusreminder.settings.acceptance

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * 验收助手（v2.9.16）：设置页子页，全屏 Dialog（照 notifications/ui/NotificationRulesDialog 样板）。
 * 分区：一键验收 → 更新自检横幅（异常标红）→ 状态核查 → 版本验收清单（AUTO 亮灯 / MANUAL 打勾）→ 导出。
 * （手动触发器区已在 v2.9.19 移除——安全触发器由一键验收串行执行，强提醒试弹/TTS 不再提供手动入口。）
 * 不加 BackHandler（项目惯例：返回键自然关 Dialog，不碰 predictive back 修复）。
 */
@Composable
fun AcceptanceDialog(onDismiss: () -> Unit) {
    val viewModel: AcceptanceViewModel = viewModel()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    // 版本分区展开状态：默认仅最新版展开，不持久化（退出重进恢复默认）
    val expandedCodes = remember { mutableStateMapOf<Long, Boolean>() }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        if (uri != null) viewModel.writeExport(uri) else viewModel.cancelExport()
    }

    LaunchedEffect(Unit) {
        viewModel.beginSession()
        viewModel.refresh()
    }
    LaunchedEffect(ui.pendingExport) {
        ui.pendingExport?.let { exportLauncher.launch(it.fileName) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.9f),
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "验收助手",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Text("✕", style = MaterialTheme.typography.titleMedium)
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // —— 一次性提示 ——
                    ui.message?.let { msg ->
                        item(key = "message") {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    TextButton(onClick = viewModel::clearMessage) { Text("知道了") }
                                }
                            }
                        }
                    }

                    // —— 更新自检横幅 ——
                    item(key = "smoke") {
                        val smoke = ui.smoke
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (smoke == null || smoke.passed) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        if (smoke == null) "更新自检：未运行"
                                        else "更新自检：${smoke.summaryLine()}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = viewModel::rerunSelfCheck,
                                        enabled = !ui.busy,
                                    ) { Text("重跑") }
                                }
                                if (smoke == null) {
                                    Text(
                                        "覆盖安装新版本后首次启动自动运行一次（只读检查）",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                } else {
                                    smoke.failures.forEach {
                                        Text("· $it", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }

                    // —— 一键验收（v2.9.19） ——
                    item(key = "oneclick") {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Button(
                                    onClick = viewModel::runOneClickAcceptance,
                                    enabled = !ui.busy,
                                ) { Text(if (ui.busy) "一键验收中…" else "一键验收") }
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    "自检 + 6 个安全触发器依次执行，报告自动进剪贴板。",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            ui.oneClickResult?.let {
                                Text("上次：$it", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    // —— 状态核查 ——
                    item(key = "state-title") { SectionTitle("状态核查") }
                    item(key = "state-body") {
                        val state = ui.state
                        if (state == null) {
                            Text("采集中…", style = MaterialTheme.typography.bodySmall)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                val dbOk = state.dbOpenOk &&
                                    state.dbVersion == AcceptanceStateChecker.EXPECTED_DB_VERSION
                                StateLine(
                                    "版本 ${state.versionName} (${state.versionCode}) · " +
                                        "数据库 " + (if (dbOk) "v${state.dbVersion} ✅" else "异常 ❌"),
                                    ok = dbOk,
                                )
                                StateLine("精确闹钟", state.permissions.exactAlarm)
                                StateLine("无障碍监控", state.permissions.accessibility)
                                StateLine("通知权限", state.permissions.postNotification)
                                StateLine("通知使用权", state.permissions.listenerEnabled)
                                StateLine("电池优化豁免", state.permissions.batteryIgnored)
                                Spacer(Modifier.height(4.dp))
                                val created = state.channels.count { it.exists }
                                Text(
                                    "通知渠道（已创建 $created/${state.channels.size}；未创建属惰性，触发后出现）",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                state.channels.forEach {
                                    Text(
                                        "· ${it.channelId}（${it.label}）：${if (it.exists) "已创建" else "未创建"}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text("周期任务", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                state.workers.forEach {
                                    Text(
                                        "· ${it.name}：${it.state ?: "未注册"}" +
                                            if (it.state == "ENQUEUED") "（ColorOS force-stop 后 enqueued ≠ 会执行）" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "下一个提醒（查库近似；OPPO 闹钟对齐约 ±40 分钟）",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (state.nextReminders.isEmpty()) {
                                    Text("· 无", style = MaterialTheme.typography.bodySmall)
                                } else {
                                    state.nextReminders.forEach { line ->
                                        Text(
                                            "· ${line.module}：${line.title ?: ""}" +
                                                (line.at?.let { " · " + AcceptanceStateChecker.clock(it) } ?: ""),
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "数据条数：${state.daoCounts.joinToString(" / ") { "${it.first} ${it.second}" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }

                    // —— 验收清单（逐版本节；旧版默认收起、最新版展开，热区仅箭头，不持久化） ——
                    AcceptanceConfig.checklists.forEach { checklist ->
                        val expanded = expandedCodes[checklist.versionCode]
                            ?: (checklist.versionCode == AcceptanceConfig.current.versionCode)
                        item(key = "cl-${checklist.versionCode}") {
                            val chevronRotation by animateFloatAsState(
                                targetValue = if (expanded) 180f else 0f,
                                label = "chevron-${checklist.versionCode}",
                            )
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        SectionTitle("${checklist.versionName}（${checklist.versionCode}）")
                                        Text(checklist.summary, style = MaterialTheme.typography.bodySmall)
                                    }
                                    // 热区只在箭头上：点标题不折叠（与设置页整卡热区是有意差异）
                                    IconButton(
                                        onClick = { expandedCodes[checklist.versionCode] = !expanded }
                                    ) {
                                        Icon(
                                            Icons.Filled.ExpandMore,
                                            contentDescription = if (expanded) "收起" else "展开",
                                            modifier = Modifier.rotate(chevronRotation),
                                        )
                                    }
                                }
                                val state = ui.state
                                val checked = ui.checkedByCode[checklist.versionCode] ?: emptySet()
                                val autoPass = checklist.items.count {
                                    it.kind == CheckKind.AUTO && state != null &&
                                        AcceptanceStateChecker.runAutoCheck(it.autoCheckerId, state).result ==
                                        AcceptanceStateChecker.AutoResult.PASS
                                }
                                val total = checklist.items.size
                                Text(
                                    "进度 ${checked.size + autoPass}/$total（AUTO 项按当前状态计）",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                HorizontalDivider(modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                        // v2.9.22：条目区常驻 + animateContentSize——展开/收起改设置页小卡同款平滑高度动画
                        item(key = "cl-items-${checklist.versionCode}") {
                            Column(modifier = Modifier.animateContentSize()) {
                                if (expanded) {
                                    checklist.items.forEach { item ->
                                        when (item.kind) {
                                            CheckKind.MANUAL -> {
                                                val isChecked = item.id in (ui.checkedByCode[checklist.versionCode] ?: emptySet())
                                                val wasInitiallyDone =
                                                    item.id in (ui.initiallyDone[checklist.versionCode] ?: emptySet())
                                                if (isChecked && wasInitiallyDone) {
                                                    // 已勾项收起：重进后变单行紧凑（打勾当下不收）；点击反勾恢复完整行
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .alpha(0.55f)
                                                            .clickable { viewModel.toggleItem(checklist.versionCode, item.id) },
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Icon(
                                                            Icons.Filled.Check,
                                                            contentDescription = "已勾选",
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                        Spacer(Modifier.width(14.dp))
                                                        Text(item.title, style = MaterialTheme.typography.bodyMedium)
                                                    }
                                                } else {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable { viewModel.toggleItem(checklist.versionCode, item.id) },
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Checkbox(
                                                            checked = isChecked,
                                                            onCheckedChange = { viewModel.toggleItem(checklist.versionCode, item.id) },
                                                        )
                                                        Column {
                                                            Text(item.title, style = MaterialTheme.typography.bodyMedium)
                                                            item.hint?.let {
                                                                Text(it, style = MaterialTheme.typography.bodySmall)
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            CheckKind.AUTO -> {
                                                val result = ui.state?.let {
                                                    AcceptanceStateChecker.runAutoCheck(item.autoCheckerId, it)
                                                }
                                                val (dot, color) = when (result?.result) {
                                                    AcceptanceStateChecker.AutoResult.PASS -> "●" to MaterialTheme.colorScheme.primary
                                                    AcceptanceStateChecker.AutoResult.FAIL -> "●" to MaterialTheme.colorScheme.error
                                                    else -> "○" to MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(dot, color = color, style = MaterialTheme.typography.titleMedium)
                                                    Spacer(Modifier.width(14.dp))
                                                    Column {
                                                        Text(item.title, style = MaterialTheme.typography.bodyMedium)
                                                        result?.let {
                                                            Text(it.detail, style = MaterialTheme.typography.bodySmall)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // —— 导出 ——
                    item(key = "export") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionTitle("导出")
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = viewModel::copyReportToClipboard,
                                    enabled = ui.state != null,
                                ) { Text("复制报告") }
                                OutlinedButton(
                                    onClick = viewModel::prepareExport,
                                    enabled = ui.state != null,
                                ) { Text("存为文件") }
                            }
                            Text(
                                "报告含自检、状态核查与全部版本进度，Markdown 格式。",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun StateLine(label: String, ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (ok) "✅" else "❌",
            color = if (ok) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}
