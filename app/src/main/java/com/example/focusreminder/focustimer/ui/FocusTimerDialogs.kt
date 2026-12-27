package com.example.focusreminder.focustimer.ui

import android.content.Intent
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.focusreminder.core.database.FocusChainEntity
import com.example.focusreminder.core.database.FocusChainPrecedentEntity
import com.example.focusreminder.core.database.FocusCheckinGoalEntity
import com.example.focusreminder.core.database.FocusTimerSessionEntity
import com.example.focusreminder.core.ui.DateTimePickerField
import com.example.focusreminder.core.ui.DurationPickerField
import com.example.focusreminder.focus.preset.FocusPreset
import com.example.focusreminder.focustimer.data.FocusLinkedItem
import com.example.focusreminder.focustimer.data.FocusTimerLogic
import com.example.focusreminder.focustimer.data.PendingReflectionPrompt
import com.example.focusreminder.focustimer.data.PendingScoutDonePrompt
import com.example.focusreminder.focustimer.data.TimerMode
import com.example.focusreminder.focustimer.data.TimerTrack
import com.example.focusreminder.focustimer.data.VerdictTrigger
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 标签与事项绑定弹窗：自由标签 + 常用历史标签 + 日程/截止/待办/作业单选。 */
@Composable
fun FocusBindDialog(
    initialLabel: String,
    initialLinked: FocusLinkedItem?,
    recentLabels: List<String>,
    linkable: FocusLinkableOptions,
    onDismiss: () -> Unit,
    onConfirm: (label: String, linked: FocusLinkedItem?) -> Unit
) {
    var label by remember(initialLabel) { mutableStateOf(initialLabel) }
    var linked by remember(initialLinked) { mutableStateOf(initialLinked) }
    val defaultTab = when (initialLinked?.type) {
        FocusTimerSessionEntity.LINK_TASK -> 1
        FocusTimerSessionEntity.LINK_TODO -> 2
        FocusTimerSessionEntity.LINK_ASSIGNMENT -> 3
        else -> 0
    }
    var tab by remember(defaultTab) { mutableIntStateOf(defaultTab) }

    val currentList = when (tab) {
        0 -> linkable.events
        1 -> linkable.tasks
        2 -> linkable.todos
        else -> linkable.assignments
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.8f)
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
                        "标签与绑定事项",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        label = ""
                        linked = null
                    }) {
                        Text("清空")
                    }
                }

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("自由标签（选填）") },
                    placeholder = { Text("例：复习、写实验报告、阅读") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (recentLabels.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        recentLabels.forEach { tag ->
                            FilterChip(
                                selected = label == tag,
                                onClick = { label = if (label == tag) "" else tag },
                                label = { Text(tag) }
                            )
                        }
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        label = { Text("日程（${linkable.events.size}）") }
                    )
                    FilterChip(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        label = { Text("截止（${linkable.tasks.size}）") }
                    )
                    FilterChip(
                        selected = tab == 2,
                        onClick = { tab = 2 },
                        label = { Text("待办（${linkable.todos.size}）") }
                    )
                    FilterChip(
                        selected = tab == 3,
                        onClick = { tab = 3 },
                        label = { Text("作业（${linkable.assignments.size}）") }
                    )
                }

                if (linked != null) {
                    Text(
                        "已绑定：${linked!!.typeLabel()} · ${linked!!.title}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (currentList.isEmpty()) {
                        item {
                            Text(
                                "暂无可选事项",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    } else {
                        items(currentList, key = { "${it.type}_${it.id}" }) { item ->
                            val isSelected = linked?.type == item.type && linked?.id == item.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        linked = if (isSelected) null else item
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        item.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    item.subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                                        Text(
                                            sub,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (isSelected) {
                                    Icon(
                                        Icons.Outlined.Check,
                                        contentDescription = "已选",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    TextButton(onClick = { onConfirm(label.trim(), linked) }) { Text("确定") }
                }
            }
        }
    }
}

/** 监控预设联动选择弹窗（含 verticalScroll 防裁切）。 */
@Composable
fun FocusPresetLinkDialog(
    presets: List<FocusPreset>,
    selectedPresetId: String?,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("监控预设联动") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "开启专注时切至所选预设；自动暂停期间保持，手动暂停、休息或结束时恢复；课表监控期间不覆盖上课预设。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(null) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = selectedPresetId == null, onClick = { onSelect(null) })
                    Text("不联动", style = MaterialTheme.typography.bodyMedium)
                }
                presets.forEach { preset ->
                    val label = if (preset.isDefault) "${preset.name}（默认）" else preset.name
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(preset.id) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedPresetId == preset.id,
                            onClick = { onSelect(preset.id) }
                        )
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

/** 手动补录专注记录弹窗（含 verticalScroll、透明点击层、未来时间拦截、多选每日打卡项）。 */
@Composable
fun FocusManualEntryDialog(
    checkinGoals: List<FocusCheckinGoalEntity>,
    defaultGoalId: Long?,
    recentLabels: List<String>,
    linkable: FocusLinkableOptions,
    onDismiss: () -> Unit,
    onSave: (
        startedAtMillis: Long,
        durationMillis: Long,
        checkinGoalIds: List<Long>,
        label: String?,
        linked: FocusLinkedItem?
    ) -> Unit
) {
    var startedAt by remember { mutableLongStateOf(System.currentTimeMillis() - 25 * 60_000L) }
    var durationMillis by remember { mutableLongStateOf(25 * 60_000L) }
    var selectedGoalIds by remember {
        mutableStateOf(if (defaultGoalId != null) setOf(defaultGoalId) else emptySet())
    }
    var label by remember { mutableStateOf("") }
    var linked by remember { mutableStateOf<FocusLinkedItem?>(null) }
    var showBind by remember { mutableStateOf(false) }

    val quickDurations = listOf(15, 25, 45, 60, 90, 120).map { it * 60_000L }
    val now = System.currentTimeMillis()
    val isFuture = startedAt > now + 60_000L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("手动补录专注") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DateTimePickerField(
                    label = "开始时间",
                    epochMillis = startedAt,
                    onDateTimeChange = { startedAt = it }
                )
                if (isFuture) {
                    Text(
                        "开始时间不能晚于现在",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                DurationPickerField(
                    label = "专注时长",
                    valueMillis = durationMillis,
                    quickOptions = quickDurations,
                    maxMillis = 12L * 60L * 60L * 1000L,
                    onChange = { durationMillis = it.coerceAtLeast(60_000L) }
                )

                val targetText = when {
                    linked != null && label.isNotBlank() -> "$label · ${linked!!.title}"
                    linked != null -> "${linked!!.typeLabel()} · ${linked!!.title}"
                    label.isNotBlank() -> label
                    else -> ""
                }
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = targetText,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("标签 / 事项（选填）") },
                        placeholder = { Text("选择标签或绑定事项") },
                        trailingIcon = { Icon(Icons.AutoMirrored.Outlined.Label, contentDescription = "选择标签或事项") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clickable { showBind = true }
                    )
                }

                if (checkinGoals.isNotEmpty()) {
                    Text("计入每日打卡（可多选）", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        checkinGoals.forEach { g ->
                            val selected = g.id in selectedGoalIds
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    selectedGoalIds = if (selected) selectedGoalIds - g.id else selectedGoalIds + g.id
                                },
                                label = { Text(g.name) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = durationMillis >= 60_000L && !isFuture,
                onClick = {
                    onSave(
                        startedAt,
                        durationMillis,
                        selectedGoalIds.toList(),
                        label.takeIf { it.isNotBlank() },
                        linked
                    )
                }
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )

    if (showBind) {
        FocusBindDialog(
            initialLabel = label,
            initialLinked = linked,
            recentLabels = recentLabels,
            linkable = linkable,
            onDismiss = { showBind = false },
            onConfirm = { newLabel, newLinked ->
                label = newLabel
                linked = newLinked
                showBind = false
            }
        )
    }
}

/** 专注链编辑弹窗：名称、就位提示、默认形态与时长、严格纪律开关、多选计入的每日打卡（默认全不选）。 */
@Composable
fun FocusChainEditorDialog(
    chain: FocusChainEntity,
    checkinGoals: List<FocusCheckinGoalEntity>,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        cue: String,
        defaultMode: TimerMode,
        defaultDurationMinutes: Int,
        checkinGoalIds: List<Long>,
        strictDisciplineEnabled: Boolean
    ) -> Unit
) {
    var name by remember(chain.id) { mutableStateOf(chain.name) }
    var cue by remember(chain.id) { mutableStateOf(chain.cue.orEmpty()) }
    var mode by remember(chain.id) { mutableStateOf(TimerMode.fromEntityMode(chain.defaultMode)) }
    var durationMillis by remember(chain.id) {
        mutableLongStateOf(chain.defaultDurationMinutes.coerceIn(1, 240) * 60_000L)
    }
    var selectedGoals by remember(chain.id) {
        mutableStateOf(FocusTimerLogic.parseGoalIds(chain.checkinGoalIdsJson).toSet())
    }
    var strictDiscipline by remember(chain.id) { mutableStateOf(chain.strictDisciplineEnabled) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑专注链") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("专注链名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cue,
                    onValueChange = { cue = it },
                    label = { Text("就位提示（选填）") },
                    placeholder = { Text("例如： 清理桌面、戴上耳机、放下手机") },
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
                HorizontalDivider()
                Text("完成后计入的每日打卡", style = MaterialTheme.typography.labelMedium)
                Text(
                    "默认不选；勾选后，完成时同步计入对应打卡（统计不重复累加）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (checkinGoals.isEmpty()) {
                    Text(
                        "暂无打卡项，可先在「每日打卡」中新建。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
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
                onClick = {
                    onSave(
                        name,
                        cue,
                        mode,
                        (durationMillis / 60_000L).toInt().coerceIn(1, 240),
                        selectedGoals.toList(),
                        strictDiscipline
                    )
                }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

/** 每日打卡项新建/编辑弹窗（含删除二次确认）。 */
@Composable
fun FocusCheckinGoalDialog(
    existing: FocusCheckinGoalEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, dailyTargetMinutes: Int) -> Unit,
    onDelete: (Long) -> Unit
) {
    var name by remember(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var targetMillis by remember(existing?.id) {
        mutableLongStateOf((existing?.dailyTargetMinutes ?: 15).coerceIn(1, 720) * 60_000L)
    }
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "新建每日打卡" else "编辑每日打卡") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("打卡名称") },
                    placeholder = { Text("例：学习、阅读、运动") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                DurationPickerField(
                    label = "每日点亮门槛",
                    valueMillis = targetMillis,
                    quickOptions = listOf(10, 15, 30, 45, 60, 120).map { it * 60_000L },
                    maxMillis = 12L * 60L * 60L * 1000L,
                    onChange = { targetMillis = it.coerceAtLeast(60_000L) }
                )
                if (existing != null) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text("删除打卡项", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.trim().isNotEmpty(),
                onClick = { onSave(name.trim(), (targetMillis / 60_000L).toInt().coerceIn(1, 720)) }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )

    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除打卡项？") },
            text = { Text("删除「${existing.name}」，历史专注记录会保留。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete(existing.id)
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("取消") }
            }
        )
    }
}

/** 「下必为例」裁决弹窗：不可点击外部关闭，必须二选一。 */
@Composable
fun FocusVerdictDialog(
    isAuxScope: Boolean,
    trigger: VerdictTrigger?,
    detail: String?,
    precedents: List<FocusChainPrecedentEntity>,
    onResolve: (breakChain: Boolean, existingPrecedentId: Long?, newReason: String?) -> Unit
) {
    var selectedPrecedentId by remember { mutableStateOf<Long?>(null) }
    var newReason by remember { mutableStateOf("") }

    val title = if (isAuxScope) "预约链裁决 · 下必为例" else "主链裁决 · 下必为例"
    val breakLabel = if (isAuxScope) "判违规 · 清零预约链" else "判违规 · 清零主链"
    val breakDesc = if (isAuxScope) {
        "预约链归零（不影响主链），下次从 #1 开始。"
    } else {
        "主链归零，本次标为已放弃（不计入统计）。"
    }
    val allowDesc = when {
        isAuxScope -> "保留预约链；此情况写入判例库，以后同类一律允许。"
        trigger == VerdictTrigger.PAUSE_TIMEOUT -> "保留主链并继续计时；此情况写入判例库，以后同类一律允许。"
        trigger == VerdictTrigger.EARLY_FINISH -> "保留主链（不加 1），满 1 分钟计入统计；此情况写入判例库。"
        else -> "保留主链，本次标为已放弃；此情况写入判例库。"
    }
    val canAllow = selectedPrecedentId != null || newReason.trim().isNotEmpty()

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.82f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                if (!detail.isNullOrBlank()) {
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    "请二选一：判违规清零，或写入判例库（下必为例，以后同类一律允许）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("援引已有判例（可选）", style = MaterialTheme.typography.titleSmall)
                    if (precedents.isEmpty()) {
                        Text(
                            "暂无此类判例",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        precedents.forEach { p ->
                            val selected = selectedPrecedentId == p.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedPrecedentId = if (selected) null else p.id
                                        if (!selected) newReason = ""
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = {
                                        selectedPrecedentId = if (selected) null else p.id
                                        if (!selected) newReason = ""
                                    }
                                )
                                Text(
                                    p.reason,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "已用 ${p.useCount} 次",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = newReason,
                        onValueChange = {
                            newReason = it
                            if (it.isNotEmpty()) selectedPrecedentId = null
                        },
                        label = { Text("或新增永久判例") },
                        placeholder = { Text("例如：临时接听重要电话、取外卖") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        allowDesc,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        enabled = canAllow,
                        onClick = { onResolve(false, selectedPrecedentId, newReason.trim().takeIf { it.isNotEmpty() }) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("下必为例 · 按判例放行")
                    }

                    HorizontalDivider(Modifier.padding(vertical = 4.dp))

                    Text(
                        breakDesc,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    OutlinedButton(
                        onClick = { onResolve(true, null, null) },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(breakLabel)
                    }
                }
            }
        }
    }
}

/** 判例库管理弹窗：分主链 / 预约链两个 Tab，支持编辑与二次确认删除。 */
@Composable
fun FocusPrecedentLibraryDialog(
    precedents: List<FocusChainPrecedentEntity>,
    onDismiss: () -> Unit,
    onUpdate: (id: Long, reason: String) -> Unit,
    onDelete: (id: Long) -> Unit
) {
    var tab by remember { mutableIntStateOf(0) } // 0=主链, 1=预约链
    var editTarget by remember { mutableStateOf<FocusChainPrecedentEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<FocusChainPrecedentEntity?>(null) }

    val mainList = remember(precedents) { precedents.filter { it.scope == FocusChainPrecedentEntity.SCOPE_MAIN } }
    val auxList = remember(precedents) { precedents.filter { it.scope == FocusChainPrecedentEntity.SCOPE_AUX } }
    val showing = if (tab == 0) mainList else auxList

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.8f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "判例库",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "关闭")
                    }
                }
                Text(
                    "判例仅作记录与援引，不会自动加入白名单。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        label = { Text("主链判例（${mainList.size}）") }
                    )
                    FilterChip(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        label = { Text("预约链判例（${auxList.size}）") }
                    )
                }
                if (showing.isEmpty()) {
                    Text(
                        "暂无此类判例",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(showing, key = { it.id }) { p ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(p.reason, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "已援引 ${p.useCount} 次",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { editTarget = p }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "编辑判例", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { deleteTarget = p }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除判例", modifier = Modifier.size(18.dp))
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
    }

    editTarget?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.reason) }
        AlertDialog(
            onDismissRequest = { editTarget = null },
            title = { Text("编辑判例") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("判例内容") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = text.trim().isNotEmpty(),
                    onClick = {
                        onUpdate(target.id, text.trim())
                        editTarget = null
                    }
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editTarget = null }) { Text("取消") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除判例？") },
            text = { Text("删除判例「${target.reason}」后无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(target.id)
                    deleteTarget = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            }
        )
    }
}

private data class LaunchableApp(val packageName: String, val label: String)

/** 允许应用白名单多选弹窗（查询全部 CATEGORY_LAUNCHER 应用，支持搜索）。 */
@Composable
fun FocusWhitelistDialog(
    initialPackages: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (packages: List<String>, labels: Map<String, String>) -> Unit
) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<LaunchableApp>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(initialPackages.toSet()) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(intent, 0)
                .mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == context.packageName) return@mapNotNull null
                    val label = ri.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                    LaunchableApp(pkg, label)
                }
                .distinctBy { it.packageName }
                .sortedWith(compareByDescending<LaunchableApp> { it.packageName in initialPackages }.thenBy { it.label })
        }
        loading = false
    }

    val filtered = remember(apps, query) {
        val q = query.trim().lowercase(Locale.getDefault())
        if (q.isEmpty()) apps else apps.filter {
            it.label.lowercase(Locale.getDefault()).contains(q) ||
                it.packageName.lowercase(Locale.getDefault()).contains(q)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "允许的应用（白名单）",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "已选 ${selected.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    "「时账」、桌面与息屏/锁屏默认放行；离开白名单满 15 秒自动暂停。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("搜索应用名或包名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (loading) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(filtered, key = { it.packageName }) { app ->
                            val isChecked = app.packageName in selected
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selected = if (isChecked) selected - app.packageName else selected + app.packageName
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { c ->
                                        selected = if (c) selected + app.packageName else selected - app.packageName
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(app.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    TextButton(onClick = {
                        val labelMap = apps.filter { it.packageName in selected }.associate { it.packageName to it.label }
                        onConfirm(selected.toList(), labelMap)
                    }) { Text("确定") }
                }
            }
        }
    }
}

/** 历史专注记录弹窗（按天分组，支持删除确认）。 */
@Composable
fun FocusHistoryDialog(
    sessions: List<FocusTimerSessionEntity>,
    onDismiss: () -> Unit,
    onRequestDelete: (FocusTimerSessionEntity) -> Unit
) {
    val zone = ZoneId.systemDefault()
    val dateFmt = remember { DateTimeFormatter.ofPattern("yyyy年M月d日 E", Locale.getDefault()) }
    val grouped = remember(sessions) {
        sessions.groupBy { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }
            .entries
            .sortedByDescending { it.key }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.86f)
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
                        "专注历史",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "关闭")
                    }
                }

                if (grouped.isEmpty()) {
                    Text(
                        "还没有专注记录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        grouped.forEach { (date, list) ->
                            item(key = "header_$date") {
                                val dayCompletedMillis = list
                                    .filter { it.status == FocusTimerSessionEntity.STATUS_COMPLETED }
                                    .sumOf { it.actualDurationMillis }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        date.format(dateFmt),
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        "有效 ${formatFocusDurationShort(dayCompletedMillis)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            items(list, key = { it.id }) { session ->
                                FocusSessionRow(
                                    session = session,
                                    onDelete = { onRequestDelete(session) }
                                )
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FocusSessionRow(
    session: FocusTimerSessionEntity,
    onDelete: () -> Unit
) {
    val zone = ZoneId.systemDefault()
    val timeFmt = remember { DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()) }
    val rangeText = remember(session.startedAt, session.endedAt) {
        val s = Instant.ofEpochMilli(session.startedAt).atZone(zone).format(timeFmt)
        val e = Instant.ofEpochMilli(session.endedAt).atZone(zone).format(timeFmt)
        "$s–$e"
    }
    val modeLabel = when {
        session.trackType == FocusTimerSessionEntity.TRACK_MANUAL -> "补录"
        session.trackType == FocusTimerSessionEntity.TRACK_CHAIN && session.chainIndex != null ->
            "专注链 #${session.chainIndex}"
        session.trackType == FocusTimerSessionEntity.TRACK_CHAIN -> "专注链"
        session.mode == FocusTimerSessionEntity.MODE_POMODORO -> "番茄钟"
        session.mode == FocusTimerSessionEntity.MODE_STOPWATCH -> "正计时"
        else -> ""
    }
    val isAbandoned = session.status == FocusTimerSessionEntity.STATUS_ABANDONED
    val statusLabel = when {
        session.chainBroken -> "已断链"
        isAbandoned -> "已放弃"
        else -> "已完成"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    session.displayTitle(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isAbandoned || session.chainBroken) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            }
            val meta = buildList {
                add(rangeText)
                if (modeLabel.isNotEmpty()) add(modeLabel)
                if (!session.linkedTitle.isNullOrBlank() && !session.label.isNullOrBlank()) {
                    add(session.label)
                }
                if (!session.precedentReason.isNullOrBlank()) {
                    add("判例：${session.precedentReason}")
                }
            }.joinToString(" · ")
            Text(
                meta,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!session.reflection.isNullOrBlank()) {
                Text(
                    "回想：${session.reflection}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            formatFocusDurationShort(session.actualDurationMillis),
            style = MaterialTheme.typography.labelMedium,
            color = if (isAbandoned) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        )
        IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
            Icon(
                Icons.Outlined.DeleteOutline,
                contentDescription = "删除记录",
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 开始前「就位确认」弹窗：展示交接棒回想与下一步、专注链指令提示或默认动作，确认后再正式开始计时。 */
@Composable
fun FocusReadyConfirmDialog(
    track: TimerTrack,
    cue: String?,
    taskLabel: String?,
    handoffReflection: String? = null,
    nextChecklistStep: String? = null,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val cleanCue = cue?.trim()?.takeIf { it.isNotEmpty() }
    val cleanHandoff = handoffReflection?.trim()?.takeIf { it.isNotEmpty() }
    val cleanNextStep = nextChecklistStep?.trim()?.takeIf { it.isNotEmpty() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("就位确认") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (track == TimerTrack.CHAIN && (cleanHandoff != null || cleanNextStep != null)) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (cleanHandoff != null) {
                                Text(
                                    "上次交接：$cleanHandoff",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                            if (cleanNextStep != null) {
                                Text(
                                    "下一步：$cleanNextStep",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
                if (track == TimerTrack.CHAIN && cleanCue != null) {
                    Text(
                        cleanCue,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "完成后点击下方按钮开始计时。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        "清理桌面、深呼吸 3 次，把注意力收回到当前任务。",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                taskLabel?.trim()?.takeIf { it.isNotEmpty() }?.let { t ->
                    Text(
                        "当前任务：$t",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("准备好了，开始专注") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

/** 专注完成后「一句话回想」弹窗（支持勾选标记本节已完成并顺位推进、合并绑定待办/作业顺手勾选，并附切科提示）。 */
@Composable
fun FocusReflectionDialog(
    prompt: PendingReflectionPrompt,
    onSave: (reflection: String?, completeCheckIn: Boolean, completeNode: Boolean) -> Unit,
    onSkip: () -> Unit
) {
    var text by remember(prompt.sessionId) { mutableStateOf("") }
    var checkIn by remember(prompt.sessionId) { mutableStateOf(false) }
    var completeNode by remember(prompt.sessionId) { mutableStateOf(prompt.suggestCompleteNode) }

    AlertDialog(
        onDismissRequest = onSkip,
        title = { Text("专注完成") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "${prompt.title} · ${prompt.durationMinutes} 分钟",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                prompt.switchSubjectHint?.takeIf { it.isNotBlank() }?.let { hint ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("一句话回想（选填）") },
                    placeholder = { Text("例：刚搞懂了什么、哪里不会、下次从哪继续") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                if (prompt.nodeId != null) {
                    val nodeLabel = prompt.nodeTitle?.takeIf { it.isNotBlank() }?.let { "「$it」" } ?: "本节"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { completeNode = !completeNode },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = completeNode, onCheckedChange = { completeNode = it })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "顺手标记${nodeLabel}已完成",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                if (prompt.suggestCompleteNode) "步骤已全勾，保存后自动切至下一节" else "保存后自动切至下一未完成节点",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                prompt.checkInPrompt?.let { cp ->
                    val kindName = FocusLinkedItem.typeLabelFor(cp.linkedType)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { checkIn = !checkIn },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = checkIn, onCheckedChange = { checkIn = it })
                        Text(
                            "顺手勾选完成$kindName「${cp.linkedTitle}」",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text, checkIn, completeNode) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onSkip) { Text("跳过") }
        }
    )
}

/** 侦查任务完成后提示弹窗：支持一键转入正式专注、顺手挂子节点/加步骤、再侦查一轮或先结束。 */
@Composable
fun FocusScoutDoneDialog(
    prompt: PendingScoutDonePrompt,
    canAddChild: Boolean = false,
    canAddStep: Boolean = false,
    onAddChild: (() -> Unit)? = null,
    onAddStep: (() -> Unit)? = null,
    onStartFormal: () -> Unit,
    onScoutAgain: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("侦查完成") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "已完成 ${prompt.durationMinutes} 分钟侦查（不影响主链）。现在开始正式专注，还是再侦查一轮？",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (prompt.track == TimerTrack.CHAIN && ((canAddChild && onAddChild != null) || (canAddStep && onAddStep != null))) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canAddChild && onAddChild != null) {
                            OutlinedButton(onClick = onAddChild) {
                                Text("+ 子节点")
                            }
                        }
                        if (canAddStep && onAddStep != null) {
                            OutlinedButton(onClick = onAddStep) {
                                Text("+ 步骤")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onStartFormal) { Text("开始正式专注") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDismiss) { Text("先结束") }
                TextButton(onClick = onScoutAgain) { Text("再侦查一轮") }
            }
        }
    )
}

/** 专注页用法速查弹窗（通过单击顶栏「专注」标题无水波纹打开）。 */
@Composable
fun FocusGuideDialog(
    scoutMinutes: Int,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("用法速查") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "怎么选",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "• 日常学习：切到「每日打卡」，点「开始专注」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "• 拖延不想动：先点「$scoutMinutes 分钟侦查」，到点再决定是否继续。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "• 难题或怕分心：切到「专注链」，开始前先确认就位。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "按钮区别",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "• 开始专注：按当前视图开始计时。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "• 预约：倒计时结束前必须开始，超时或取消需裁决。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "• 侦查：仅作起步，不加主链，中途结束不裁决。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "顺手提示",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "• 判例库在裁决时自动显示，平时无需打开。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "• 忘记计时，点右上角「+」补录。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("知道了") }
        }
    )
}

fun formatFocusDurationShort(millis: Long): String {
    val totalMinutes = millis / 60_000L
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 && minutes > 0 -> "${hours}小时${minutes}分"
        hours > 0 -> "${hours}小时"
        minutes > 0 -> "${minutes}分"
        else -> "${(millis / 1000L).coerceAtLeast(0L)}秒"
    }
}
