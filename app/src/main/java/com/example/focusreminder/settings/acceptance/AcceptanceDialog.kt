package com.example.focusreminder.settings.acceptance

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * 验收助手（v2.9.16）：设置页子页，全屏 Dialog（照 notifications/ui/NotificationRulesDialog 样板）。
 * 分区：一次性提示 → 更新自检行（版本号·自检结果+重跑）→ 一键验收 → 通知渠道（默认收起）→
 * 「显示已验收版本」开关 → 版本验收清单（最新在前，进度满的节默认隐藏；AUTO 亮灯 / MANUAL 打勾）→ 导出。
 * （v2.10.0：状态核查块整块移除——权限 5 行与设置页「权限与监控」重复，周期任务/下一提醒/DB
 * 由各节 AUTO 项承担；渠道块独立可收起；列表 UI 层倒序，AcceptanceConfig 数据顺序不动。）
 * （手动触发器区已在 v2.9.19 移除——安全触发器由一键验收串行执行，强提醒试弹/TTS 不再提供手动入口。）
 * 不加 BackHandler（项目惯例：返回键自然关 Dialog，不碰 predictive back 修复）。
 */
@Composable
fun AcceptanceDialog(onDismiss: () -> Unit) {
    val viewModel: AcceptanceViewModel = viewModel()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    // 版本分区展开状态：默认仅最新版展开，不持久化（退出重进恢复默认）
    val expandedCodes = remember { mutableStateMapOf<Long, Boolean>() }
    val context = LocalContext.current
    // v2.10.0 ④：「显示已验收版本」开关（默认关，落 prefs 跨会话记住）
    var showAccepted by remember { mutableStateOf(AcceptancePrefs.showAccepted(context)) }
    // v2.10.0 ①：渠道块展开状态（会话内，默认收起）
    var channelsExpanded by remember { mutableStateOf(false) }

    // v2.10.0 ④⑤：进度与「已验收」判定同源——AUTO 项按当前状态计；数据顺序不动，仅 UI 层过滤+倒序
    val stateNow = ui.state
    fun passedCount(checklist: VersionChecklist): Int {
        val checked = ui.checkedByCode[checklist.versionCode] ?: emptySet()
        val autoPass = if (stateNow == null) 0 else checklist.items.count {
            it.kind == CheckKind.AUTO &&
                AcceptanceStateChecker.runAutoCheck(it.autoCheckerId, stateNow).result ==
                AcceptanceStateChecker.AutoResult.PASS
        }
        return checked.size + autoPass
    }
    fun isAccepted(checklist: VersionChecklist): Boolean =
        stateNow != null && passedCount(checklist) >= checklist.items.size
    val visibleChecklists = AcceptanceConfig.checklists
        .filter { showAccepted || !isAccepted(it) }
        .reversed()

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
                                    val verLabel = ui.state?.let { "${it.versionName} (${it.versionCode})" }
                                        ?: "${AcceptanceConfig.current.versionName} (${AcceptanceConfig.current.versionCode})"
                                    Text(
                                        if (smoke == null) "$verLabel · 自检未运行"
                                        else if (smoke.passed) "$verLabel · 自检已通过（${smoke.passCount} 项）"
                                        else "$verLabel · 自检异常 ${smoke.failures.size} 项（通过 ${smoke.passCount} 项）",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = viewModel::rerunSelfCheck,
                                        enabled = !ui.busy,
                                    ) { Text("自检") }
                                }
                                if (smoke == null) {
                                    Text(
                                        "新版本首次启动时自动运行",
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

                    // —— 通知渠道（v2.10.0 ①：独立可收起块，默认收起；热区仅箭头，与版本节一致） ——
                    item(key = "channels") {
                        val channelsState = ui.state
                        val chevronRotation by animateFloatAsState(
                            targetValue = if (channelsExpanded) 180f else 0f,
                            label = "chevron-channels",
                        )
                        Column(modifier = Modifier.animateContentSize()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (channelsState == null) "通知渠道 · 采集中…"
                                    else "通知渠道 · 已创建 ${channelsState.channels.count { it.exists }}/" +
                                        "${channelsState.channels.size}（未创建属惰性，触发后出现）",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { channelsExpanded = !channelsExpanded }) {
                                    Icon(
                                        Icons.Filled.ExpandMore,
                                        contentDescription = if (channelsExpanded) "收起" else "展开",
                                        modifier = Modifier.rotate(chevronRotation),
                                    )
                                }
                            }
                            if (channelsExpanded) {
                                if (channelsState == null) {
                                    Text("采集中…", style = MaterialTheme.typography.bodySmall)
                                } else {
                                    channelsState.channels.forEach {
                                        Text(
                                            "· ${it.channelId}（${it.label}）：${if (it.exists) "已创建" else "未创建"}",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // —— 「显示已验收版本」开关（v2.10.0 ④：默认关，落 prefs） ——
                    item(key = "show-accepted") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "显示已验收版本",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = showAccepted,
                                onCheckedChange = {
                                    showAccepted = it
                                    AcceptancePrefs.setShowAccepted(context, it)
                                },
                            )
                        }
                    }

                    if (visibleChecklists.isEmpty()) {
                        item(key = "cl-empty") {
                            Text(
                                "已验收版本已全部隐藏（打开上方开关可查看）",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }

                    // —— 验收清单（v2.10.0：最新在前、进度满的节默认隐藏；展开状态不持久化，热区仅箭头） ——
                    visibleChecklists.forEach { checklist ->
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
                                val total = checklist.items.size
                                Text(
                                    "进度 ${passedCount(checklist)}/$total（AUTO 项按当前状态计）",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                HorizontalDivider(modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                        // v2.9.22：条目区常驻 + animateContentSize——展开/收起改设置页小卡同款平滑高度动画
                        // v2.18.0（方案 B）：小卡容器 + 标题/说明层级 + 三类行顶部左对齐统一 36dp 槽位 + 当次打勾降透明 + hint 按分号拆点
                        item(key = "cl-items-${checklist.versionCode}") {
                            Column(
                                modifier = Modifier.animateContentSize(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (expanded) {
                                    checklist.items.forEach { item ->
                                        when (item.kind) {
                                            CheckKind.MANUAL -> {
                                                val isChecked = item.id in (ui.checkedByCode[checklist.versionCode] ?: emptySet())
                                                val wasInitiallyDone =
                                                    item.id in (ui.initiallyDone[checklist.versionCode] ?: emptySet())
                                                if (isChecked && wasInitiallyDone) {
                                                    // 已勾项收起：重进后变单行紧凑（打勾当下不收）；点击反勾恢复完整行
                                                    Surface(
                                                        shape = RoundedCornerShape(12.dp),
                                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                        modifier = Modifier.fillMaxWidth(),
                                                    ) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clickable { viewModel.toggleItem(checklist.versionCode, item.id) }
                                                                .padding(start = 6.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
                                                                .alpha(0.55f),
                                                            verticalAlignment = Alignment.Top,
                                                        ) {
                                                            Box(
                                                                modifier = Modifier.size(width = 36.dp, height = 22.dp),
                                                                contentAlignment = Alignment.Center,
                                                            ) {
                                                                Icon(
                                                                    Icons.Filled.Check,
                                                                    contentDescription = "已勾选",
                                                                    tint = MaterialTheme.colorScheme.primary,
                                                                    modifier = Modifier.size(18.dp),
                                                                )
                                                            }
                                                            Text(
                                                                item.title,
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                fontWeight = FontWeight.Medium,
                                                                modifier = Modifier.weight(1f),
                                                            )
                                                        }
                                                    }
                                                } else {
                                                    Surface(
                                                        shape = RoundedCornerShape(12.dp),
                                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                        modifier = Modifier.fillMaxWidth(),
                                                    ) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clickable { viewModel.toggleItem(checklist.versionCode, item.id) }
                                                                .padding(start = 6.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
                                                                .alpha(if (isChecked) 0.55f else 1f),
                                                            verticalAlignment = Alignment.Top,
                                                        ) {
                                                            Box(
                                                                modifier = Modifier.size(width = 36.dp, height = 22.dp),
                                                                contentAlignment = Alignment.Center,
                                                            ) {
                                                                Checkbox(
                                                                    checked = isChecked,
                                                                    onCheckedChange = null,
                                                                )
                                                            }
                                                            Column(
                                                                modifier = Modifier.weight(1f),
                                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                                            ) {
                                                                Text(
                                                                    item.title,
                                                                    style = MaterialTheme.typography.bodyMedium,
                                                                    fontWeight = FontWeight.Medium,
                                                                )
                                                                item.hint?.takeIf { it.isNotBlank() }?.let {
                                                                    AcceptanceHintText(it)
                                                                }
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
                                                Surface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                                    modifier = Modifier.fillMaxWidth(),
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(start = 6.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                                                        verticalAlignment = Alignment.Top,
                                                    ) {
                                                        Box(
                                                            modifier = Modifier.size(width = 36.dp, height = 22.dp),
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            Text(dot, color = color, style = MaterialTheme.typography.titleMedium)
                                                        }
                                                        Column(
                                                            modifier = Modifier.weight(1f),
                                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                                        ) {
                                                            Text(
                                                                item.title,
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                fontWeight = FontWeight.Medium,
                                                            )
                                                            result?.let {
                                                                Text(
                                                                    it.detail,
                                                                    style = MaterialTheme.typography.bodySmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    lineHeight = 18.sp,
                                                                )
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
private fun AcceptanceHintText(hint: String) {
    val parts = remember(hint) {
        hint.split('；', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }
    val style = MaterialTheme.typography.bodySmall
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    if (parts.size <= 1) {
        Text(
            text = parts.firstOrNull() ?: hint.trim(),
            style = style,
            color = color,
            lineHeight = 18.sp,
        )
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            parts.forEach { part ->
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = "· ",
                        style = style,
                        color = color,
                        lineHeight = 18.sp,
                    )
                    Text(
                        text = part,
                        style = style,
                        color = color,
                        lineHeight = 18.sp,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
