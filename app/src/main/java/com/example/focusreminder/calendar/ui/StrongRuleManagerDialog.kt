package com.example.focusreminder.calendar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.focusreminder.core.notification.NotificationRules
import com.example.focusreminder.core.strongreminder.StrongColorPaletteRow
import com.example.focusreminder.core.strongreminder.StrongNameRules
import com.example.focusreminder.core.strongreminder.StrongReminderCard
import com.example.focusreminder.core.strongreminder.StrongReminderConfig

/**
 * 强提醒按名管理（v2.9.14 追加）：四类条目按名称聚合，每名一行（色点+类型+名称+开关），
 * 点开编辑：颜色/提醒文案/播报文案/提前量（待办无提前量）。开关与颜色批量写同名实体；
 * 文案/播报/提前量存按名规则表，运行时优先于全局默认。
 */
/** 按名聚合的一行：同名条目共享开关/颜色，点开编辑文案/播报/提前量。 */
private data class StrongRuleRow(
    val type: String,
    val name: String,
    val enabled: Boolean,
    val colorHex: String?
)

@Composable
fun StrongRuleManagerDialog(
    viewModel: CalendarViewModel,
    onDismiss: () -> Unit
) {
    val icsEvents by viewModel.icsEvents.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activeTodos by viewModel.activeTodos.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<StrongRuleRow?>(null) }

    // v2.11.0 通知规则收编：五类到点弹普通通知的总开关（常驻汇总/强提醒链不拦）
    val context = androidx.compose.ui.platform.LocalContext.current
    var rules by remember { mutableStateOf(NotificationRules.load(context)) }
    fun toggleRule(transform: (NotificationRules.State) -> NotificationRules.State) {
        val next = transform(rules)
        NotificationRules.save(context, next)
        rules = next
    }

    // 仅列当前生效的：已结束日程/停用或已过期提醒/已结束的非重复课程不显示
    val now = remember { System.currentTimeMillis() }
    val today = remember { java.time.LocalDate.now().toString() }

    val rows: List<StrongRuleRow> = remember(icsEvents, state.events, activeTodos, state.reminders, now, today) {
        buildList {
            icsEvents
                .groupBy { it.title.trim() }
                .filter { (_, list) -> list.any { it.rrule != null || it.endAt >= now } }
                .forEach { (name, list) ->
                    add(StrongRuleRow(StrongReminderCard.TYPE_COURSE, name, list.any { it.strongReminderEnabled }, list.firstOrNull { it.strongReminderColor != null }?.strongReminderColor))
                }
            state.events
                .groupBy { it.title.trim() }
                .filter { (_, list) -> list.any { it.endAt >= now } }
                .forEach { (name, list) ->
                    add(StrongRuleRow(StrongReminderCard.TYPE_SCHEDULE, name, list.any { it.strongReminderEnabled }, list.firstOrNull { it.strongReminderColor != null }?.strongReminderColor))
                }
            activeTodos
                .groupBy { it.title.trim() }
                .forEach { (name, list) ->
                    add(StrongRuleRow(StrongReminderCard.TYPE_TODO, name, list.any { it.strongReminderEnabled }, list.firstOrNull { it.strongReminderColor != null }?.strongReminderColor))
                }
            state.reminders
                .groupBy { (it.title ?: "").trim() }
                .filter { it.key.isNotBlank() }
                .filter { (_, list) ->
                    list.any { item ->
                        item.enabled && ((item.endDate ?: item.startDate) >= today)
                    }
                }
                .forEach { (name, list) ->
                    add(StrongRuleRow(StrongReminderCard.TYPE_REMINDER, name, list.any { it.strongReminderEnabled }, list.firstOrNull { it.strongReminderColor != null }?.strongReminderColor))
                }
        }.sortedWith(compareBy({ typeOrder(it.type) }, { it.name }))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成") }
        },
        title = { Text("通知管理") },
        text = {
            // v2.11.0：通知规则区加入后内容超弹窗高，整列加滚动（列表触摸归 LazyColumn，
            // 其余区域滚外层；不加则底部开关被裁掉且不可达）
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text("强提醒 · 按名称", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    "同名条目一起生效：开关、底色批量写入；文案与提前量按名称记住。点名称编辑。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(rows, key = { it.type + it.name }) { row ->
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { editing = row }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(
                                            row.colorHex?.let {
                                                runCatching {
                                                    Color(android.graphics.Color.parseColor(it))
                                                }.getOrDefault(StrongRuleDotColor(row.type))
                                            } ?: StrongRuleDotColor(row.type)
                                        )
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    typeLabel(row.type),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(36.dp)
                                )
                                Text(
                                    row.name.ifBlank { "（未命名）" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                                Switch(
                                    checked = row.enabled,
                                    onCheckedChange = { checked ->
                                        // 开关只批量写实体，不动已存的文案/提前量规则
                                        viewModel.setStrongEnabledByName(
                                            row.type, row.name, checked, row.colorHex
                                        )
                                    }
                                )
                            }
                            HorizontalDivider()
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(Modifier.height(12.dp))
                Text("通知规则 · 到点弹总开关", style = MaterialTheme.typography.titleSmall)
                NotificationRuleRow("日程提醒（含课程）", rules.calendarReminder) {
                    toggleRule { it.copy(calendarReminder = !it.calendarReminder) }
                }
                NotificationRuleRow("提醒", rules.reminderAlert) {
                    toggleRule { it.copy(reminderAlert = !it.reminderAlert) }
                }
                NotificationRuleRow("截止提醒", rules.taskDue) {
                    toggleRule { it.copy(taskDue = !it.taskDue) }
                }
                NotificationRuleRow("待办通知", rules.todo) {
                    toggleRule { it.copy(todo = !it.todo) }
                }
                NotificationRuleRow("作业到点提醒", rules.assignmentDue) {
                    toggleRule { it.copy(assignmentDue = !it.assignmentDue) }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "只停到点弹的普通通知：常驻汇总照发，强提醒按各条目开关。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "逐条提前量与文案在各条目的编辑里。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )

    editing?.let { row ->
        StrongRuleEditDialog(
            row = row,
            viewModel = viewModel,
            onDismiss = { editing = null }
        )
    }
}

@Composable
private fun StrongRuleEditDialog(
    row: StrongRuleRow,
    viewModel: CalendarViewModel,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val rule = remember(row.type, row.name) {
        StrongNameRules.get(context, row.type, row.name)
    }
    val globalConfig = remember { StrongReminderConfig.load(context) }
    var colorHex by remember(row.type, row.name) { mutableStateOf(row.colorHex) }
    var template by remember(row.type, row.name) { mutableStateOf(rule?.template.orEmpty()) }
    var ttsTemplate by remember(row.type, row.name) { mutableStateOf(rule?.ttsTemplate.orEmpty()) }
    var leadText by remember(row.type, row.name) {
        mutableStateOf(rule?.leadMinutes?.toString().orEmpty())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑：${row.name.ifBlank { "（未命名）" }}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StrongColorPaletteRow(
                    label = "卡片底色",
                    selectedHex = colorHex,
                    onSelect = { colorHex = it }
                )
                if (row.type != StrongReminderCard.TYPE_TODO) {
                    OutlinedTextField(
                        value = leadText,
                        onValueChange = { leadText = it.filter { c -> c.isDigit() }.take(3) },
                        label = {
                            Text(
                                if (row.type == StrongReminderCard.TYPE_REMINDER) "提前量（分钟，改全部同名提醒）"
                                else "提前量（分钟，留空用全局）"
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = template,
                    onValueChange = { template = it },
                    label = { Text("提醒文案（留空用全局；{标题}{教室}{分钟}）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ttsTemplate,
                    onValueChange = { ttsTemplate = it },
                    label = { Text("播报内容（留空读当次卡片）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "当前全局文案：${globalConfig.templateFor(row.type)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                viewModel.saveStrongRule(
                    type = row.type,
                    name = row.name,
                    enabled = row.enabled,
                    colorHex = colorHex,
                    template = template.trim().ifBlank { null },
                    ttsTemplate = ttsTemplate.trim().ifBlank { null },
                    leadMinutes = leadText.toIntOrNull()
                )
                onDismiss()
            }) { Text("保存并生效") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

private fun typeOrder(type: String): Int = when (type) {
    StrongReminderCard.TYPE_COURSE -> 0
    StrongReminderCard.TYPE_SCHEDULE -> 1
    StrongReminderCard.TYPE_TODO -> 2
    else -> 3
}

private fun typeLabel(type: String): String = when (type) {
    StrongReminderCard.TYPE_COURSE -> "课程"
    StrongReminderCard.TYPE_SCHEDULE -> "日程"
    StrongReminderCard.TYPE_TODO -> "待办"
    else -> "提醒"
}

/** 未选色时列表色点的显示色（课程=天蓝，其余=深磨砂）。 */
private fun StrongRuleDotColor(type: String): Color = Color(
    if (type == StrongReminderCard.TYPE_COURSE) 0xFF4FC3F7.toInt() else 0xFF202124.toInt()
)

/** v2.11.0 通知规则区的一行：类别名 + 总开关。 */
@Composable
private fun NotificationRuleRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = { onToggle() })
    }
}
