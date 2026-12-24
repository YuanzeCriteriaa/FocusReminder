package com.example.focusreminder.focustimer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.focusreminder.core.database.FocusChainEntity
import com.example.focusreminder.core.database.FocusCheckinGoalEntity
import com.example.focusreminder.core.ui.DurationPickerField
import com.example.focusreminder.focustimer.data.ChainNodeSummary
import com.example.focusreminder.focustimer.data.ChainTreeSnapshot
import com.example.focusreminder.focustimer.data.TimerMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 新建专注链弹窗（v2.18.0 单活跃链，自动创建同名根节点；严格纪律默认关）。 */
@Composable
fun CreateFocusChainDialog(
    checkinGoals: List<FocusCheckinGoalEntity>,
    onDismiss: () -> Unit,
    onCreate: (
        name: String,
        cue: String,
        defaultMode: TimerMode,
        defaultDurationMinutes: Int,
        checkinGoalIds: List<Long>,
        strictDisciplineEnabled: Boolean
    ) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var cue by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(TimerMode.POMODORO) }
    var durationMillis by remember { mutableLongStateOf(25 * 60_000L) }
    var selectedGoals by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var strictDiscipline by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建专注链") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("任务名称") },
                    placeholder = { Text("例：期末复习、实验报告、阅读") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cue,
                    onValueChange = { cue = it },
                    label = { Text("就位提示（选填）") },
                    placeholder = { Text("例：清理桌面、戴上耳机、放下手机") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("默认计时形态", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mode == TimerMode.POMODORO,
                        onClick = { mode = TimerMode.POMODORO },
                        label = { Text("倒计时") }
                    )
                    FilterChip(
                        selected = mode == TimerMode.STOPWATCH,
                        onClick = { mode = TimerMode.STOPWATCH },
                        label = { Text("正计时") }
                    )
                }
                if (mode == TimerMode.POMODORO) {
                    DurationPickerField(
                        label = "目标时长",
                        valueMillis = durationMillis,
                        quickOptions = listOf(15, 25, 45, 60, 90, 120).map { it * 60_000L },
                        maxMillis = 4L * 60L * 60L * 1000L,
                        onChange = { durationMillis = it.coerceAtLeast(60_000L) }
                    )
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { strictDiscipline = !strictDiscipline },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("启用严格纪律（下必为例）", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "开启后暂停超时、提前结束倒计时或取消预约需裁决，仅约束单节，不清空已完成节点。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = strictDiscipline, onCheckedChange = { strictDiscipline = it })
                }
                if (checkinGoals.isNotEmpty()) {
                    HorizontalDivider()
                    Text("完成后计入的每日打卡", style = MaterialTheme.typography.labelMedium)
                    checkinGoals.forEach { goal ->
                        val checked = goal.id in selectedGoals
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedGoals = if (checked) selectedGoals - goal.id else selectedGoals + goal.id
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { c ->
                                    selectedGoals = if (c) selectedGoals + goal.id else selectedGoals - goal.id
                                }
                            )
                            Text(
                                "${goal.name}（每日 ${goal.dailyTargetMinutes} 分钟）",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.trim().isNotEmpty(),
                onClick = {
                    onCreate(
                        name.trim(),
                        cue.trim(),
                        mode,
                        (durationMillis / 60_000L).toInt().coerceIn(1, 240),
                        selectedGoals.toList(),
                        strictDiscipline
                    )
                }
            ) { Text("创建") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

/** 新建 / 编辑导图节点弹窗（对已有耗时或步骤的叶子首次拆子时给出保留提示）。 */
@Composable
fun NodeEditorDialog(
    dialogTitle: String,
    initialTitle: String = "",
    confirmLabel: String = "确定",
    showSplitRetainNotice: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (title: String) -> Unit
) {
    var title by remember(dialogTitle, initialTitle) { mutableStateOf(initialTitle) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("节点名称") },
                    placeholder = { Text("例：第一章、刷课后题、整理错题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (showSplitRetainNotice) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "原耗时保留在父节点汇总，原步骤转为只读；后续计时请选新建的子节点。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.trim().isNotEmpty(),
                onClick = { onConfirm(title.trim()) }
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

/** 删除节点二次确认弹窗。 */
@Composable
fun DeleteNodeConfirmDialog(
    nodeTitle: String,
    hasChildren: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("删除节点？") },
        text = {
            Text(
                if (hasChildren) {
                    "删除「$nodeTitle」及其子节点，历史专注记录会保留。"
                } else {
                    "删除「$nodeTitle」，历史专注记录会保留。"
                }
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("删除", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

/** 结链确认弹窗（支持标记完成归档或放弃归档）。 */
@Composable
fun FinishChainConfirmDialog(
    chainName: String,
    completed: Boolean,
    leafDone: Int,
    leafTotal: Int,
    totalMillis: Long,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (completed) "结链完成？" else "放弃专注链？") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (completed) {
                        "「$chainName」标为已完成并归档，之后可新建专注链。"
                    } else {
                        "「$chainName」标为已放弃并归档，历史记录与已完成节点仍可查看。"
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "进度 $leafDone/$leafTotal 节 · 累计 ${formatFocusDurationShort(totalMillis)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    if (completed) "确认完成" else "确认放弃",
                    color = if (completed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

/** 归档专注链列表与只读树结构详情弹窗（支持删除归档）。 */
@Composable
fun ArchivedChainsDialog(
    archivedChains: List<FocusChainEntity>,
    loadSnapshot: suspend (Long) -> ChainTreeSnapshot,
    onDismiss: () -> Unit,
    onDeleteArchived: (Long) -> Unit
) {
    val zone = ZoneId.systemDefault()
    val dateFmt = remember { DateTimeFormatter.ofPattern("yyyy/M/d HH:mm", Locale.getDefault()) }
    var viewingChain by remember { mutableStateOf<FocusChainEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<FocusChainEntity?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.84f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (viewingChain == null) "归档专注链" else viewingChain!!.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (viewingChain != null) {
                        TextButton(onClick = { viewingChain = null }) { Text("返回列表") }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "关闭")
                    }
                }

                val detailChain = viewingChain
                if (detailChain != null) {
                    ArchivedChainDetailContent(
                        chain = detailChain,
                        loadSnapshot = loadSnapshot,
                        modifier = Modifier.weight(1f)
                    )
                } else if (archivedChains.isEmpty()) {
                    Text(
                        "暂无归档记录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(archivedChains, key = { it.id }) { chain ->
                            val isDone = chain.status == FocusChainEntity.STATUS_COMPLETED
                            val ts = chain.archivedAt ?: chain.updatedAt
                            val timeText = remember(ts) {
                                if (ts > 0L) Instant.ofEpochMilli(ts).atZone(zone).format(dateFmt) else ""
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewingChain = chain }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            chain.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Text(
                                            if (isDone) "已完成" else "已放弃",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isDone) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                    if (timeText.isNotEmpty()) {
                                        Text(
                                            "归档于 $timeText · 主链 #${chain.mainCount}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { deleteTarget = chain },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "删除归档",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除归档？") },
            text = { Text("删除归档「${target.name}」及其节点后无法恢复，历史专注记录会保留。") },
            confirmButton = {
                TextButton(onClick = {
                    if (viewingChain?.id == target.id) viewingChain = null
                    onDeleteArchived(target.id)
                    deleteTarget = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun ArchivedChainDetailContent(
    chain: FocusChainEntity,
    loadSnapshot: suspend (Long) -> ChainTreeSnapshot,
    modifier: Modifier = Modifier
) {
    var snapshot by remember(chain.id) { mutableStateOf<ChainTreeSnapshot?>(null) }
    LaunchedEffect(chain.id) {
        snapshot = loadSnapshot(chain.id)
    }
    val snap = snapshot
    if (snap == null) {
        Column(
            modifier = modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "进度 ${snap.leafDone}/${snap.leafTotal} 节 · 累计 ${formatFocusDurationShort(snap.totalMillis)}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        chain.cue?.takeIf { it.isNotBlank() }?.let { cue ->
            Text(
                text = "就位提示：$cue",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        HorizontalDivider()
        if (snap.isEmpty) {
            Text(
                "暂无节点记录",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(snap.orderedIds, key = { it }) { id ->
                    val node: ChainNodeSummary = snap.nodesById[id] ?: return@items
                    val indent = ((node.depth - 1).coerceAtLeast(0) * 16).dp
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = indent, top = 4.dp, bottom = 4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = node.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (node.isRoot) FontWeight.SemiBold else FontWeight.Normal,
                                textDecoration = if (node.isCompleted && !node.isRoot) {
                                    TextDecoration.LineThrough
                                } else {
                                    TextDecoration.None
                                },
                                color = if (node.isCompleted && !node.isRoot) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.weight(1f)
                            )
                            val meta = buildString {
                                if (!node.isLeaf) append("${node.leafDone}/${node.leafTotal}")
                                if (node.checklistTotal > 0) {
                                    if (isNotEmpty()) append(" · ")
                                    append("清单 ${node.checklistDone}/${node.checklistTotal}")
                                }
                                if (node.totalMillis > 0L) {
                                    if (isNotEmpty()) append(" · ")
                                    append(formatFocusDurationShort(node.totalMillis))
                                }
                            }
                            if (meta.isNotEmpty()) {
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    meta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (node.checklist.isNotEmpty()) {
                            Spacer(Modifier.height(2.dp))
                            node.checklist.forEach { step ->
                                Text(
                                    text = "${if (step.done) "✓" else "○"} ${step.text}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 12.dp, top = 1.dp)
                                )
                            }
                        }
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                    )
                }
            }
        }
    }
}
