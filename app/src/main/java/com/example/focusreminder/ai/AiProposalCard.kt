package com.example.focusreminder.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.focusreminder.core.database.BookAccountEntity
import com.example.focusreminder.core.database.BookCategoryEntity
import com.example.focusreminder.core.database.FocusCheckinGoalEntity
import com.example.focusreminder.core.database.TodoEntity
import com.example.focusreminder.core.ui.DateTimePickerField
import com.example.focusreminder.focustimer.data.TimerMode
import com.example.focusreminder.focustimer.data.TimerTrack
import com.example.focusreminder.focustimer.ui.FocusPrepareIntent
import com.google.gson.JsonArray
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val AmberWarningBg = Color(0xFFFFF3CD)
private val AmberWarningContent = Color(0xFF9A6700)

/**
 * 3C 独立提案卡片（位于全宽无边框 AI 正文下方，带左侧主题强调色条）：
 * - 4A：批量勾选 + 统一「确认写入（N 项）」；点单行弹窗就地微调并即时落库；写入后整卡锁灰；
 * - 9A：同会话追改产生新卡后，旧 PENDING 自动置 SUPERSEDED 锁灰；
 * - 10A：已写入锁灰卡右上角提供「去查看 ›」回传目标模块与日期跳转主页；
 * - 13A：PENDING 态在行末前置标黄展示日程撞车 / 精确闹钟权限异常。
 */
@Composable
fun AiProposalCard(
    envelope: ProposalEnvelope,
    status: ProposalCardStatus,
    validations: Map<String, ProposalValidationResult>,
    isCommitting: Boolean,
    destination: ProposalDestination?,
    accounts: List<BookAccountEntity>,
    categories: List<BookCategoryEntity>,
    onToggleItem: (proposalId: String) -> Unit,
    onSaveEditedItem: (ProposalItem) -> Unit,
    onCommit: () -> Unit,
    onNavigateToDestination: (ProposalDestination) -> Unit,
    modifier: Modifier = Modifier,
    checkinGoals: List<FocusCheckinGoalEntity> = emptyList()
) {
    val isPending = status == ProposalCardStatus.PENDING
    val isCommitted = status == ProposalCardStatus.COMMITTED
    val isSuperseded = status == ProposalCardStatus.SUPERSEDED
    val isLocked = !isPending

    var editingItem by remember { mutableStateOf<ProposalItem?>(null) }

    val selectedCommitableItems = remember(envelope.proposals, validations) {
        envelope.proposals.filter { item ->
            val validation = validations[item.id]
            val supported = validation?.canCommit ?: isKnownType(item.type)
            item.selected && supported
        }
    }
    val selectedCommitableCount = selectedCommitableItems.size
    val onlyPrepare = selectedCommitableItems.isNotEmpty() &&
        selectedCommitableItems.all { canonicalCategory(it.type) == ProposalItem.TYPE_FOCUS_PREPARE }

    val accentColor = when (status) {
        ProposalCardStatus.PENDING -> MaterialTheme.colorScheme.primary
        ProposalCardStatus.COMMITTED -> MaterialTheme.colorScheme.outline
        ProposalCardStatus.SUPERSEDED -> MaterialTheme.colorScheme.outlineVariant
    }
    val cardContainerColor = if (isLocked) {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (isSuperseded) 0.62f else if (isCommitted) 0.80f else 1f),
        shape = RoundedCornerShape(14.dp),
        color = cardContainerColor,
        tonalElevation = if (isPending) 1.dp else 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            // 3C 左侧主题强调色条
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(accentColor)
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // 顶行：卡片标题 + 三态徽标 + 10A「去查看 ›」
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = envelope.cardTitle.ifBlank { "待确认操作" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        StatusPill(status = status)
                    }

                    // 10A 锁灰卡右上角「去查看 ›」
                    if (isCommitted && destination != null) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onNavigateToDestination(destination) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "去查看",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                            Icon(
                                imageVector = Icons.Outlined.ChevronRight,
                                contentDescription = "去查看",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // 提案逐行列表
                envelope.proposals.forEachIndexed { index, item ->
                    val validation = validations[item.id]
                    val canCommitItem = validation?.canCommit ?: isKnownType(item.type)
                    val warnings = if (isPending) validation?.warnings.orEmpty() else emptyList()

                    ProposalItemRow(
                        item = item,
                        isPending = isPending,
                        canCommitItem = canCommitItem,
                        warnings = warnings,
                        onToggle = { onToggleItem(item.id) },
                        onClickEdit = {
                            if (isPending && isKnownType(item.type)) {
                                editingItem = item
                            }
                        }
                    )

                    if (index < envelope.proposals.lastIndex) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                        )
                    }
                }

                // 4A 统一底部写入操作条（仅 PENDING 态显示）
                if (isPending) {
                    Spacer(Modifier.height(2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "点单行可微调参数",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onCommit,
                            enabled = selectedCommitableCount > 0 && !isCommitting
                        ) {
                            if (isCommitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(if (onlyPrepare) "准备中…" else "写入中…")
                            } else if (onlyPrepare) {
                                Text("确认并前往")
                            } else {
                                Text("确认写入（${selectedCommitableCount} 项）")
                            }
                        }
                    }
                }
            }
        }
    }

    editingItem?.let { target ->
        ProposalEditDialog(
            item = target,
            accounts = accounts,
            categories = categories,
            checkinGoals = checkinGoals,
            onDismiss = { editingItem = null },
            onConfirm = { updated ->
                onSaveEditedItem(updated)
                editingItem = null
            }
        )
    }
}

@Composable
private fun StatusPill(status: ProposalCardStatus) {
    val (label, bg, fg) = when (status) {
        ProposalCardStatus.PENDING -> Triple(
            "待确认",
            AmberWarningBg,
            AmberWarningContent
        )
        ProposalCardStatus.COMMITTED -> Triple(
            "已写入",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        ProposalCardStatus.SUPERSEDED -> Triple(
            "已替代",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun ProposalItemRow(
    item: ProposalItem,
    isPending: Boolean,
    canCommitItem: Boolean,
    warnings: List<ProposalWarning>,
    onToggle: () -> Unit,
    onClickEdit: () -> Unit
) {
    val editable = isPending && isKnownType(item.type)
    val typeMeta = proposalTypeMeta(item.type)
    val summaryLine = remember(item) { formatProposalSummary(item) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = editable, onClick = onClickEdit)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = item.selected && canCommitItem,
                onCheckedChange = if (isPending && canCommitItem) {
                    { onToggle() }
                } else {
                    null
                },
                enabled = isPending && canCommitItem,
                modifier = Modifier.size(36.dp)
            )

            Spacer(Modifier.width(4.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    ) {
                        Text(
                            text = if (item.isUpdate) "${typeMeta}·改" else typeMeta,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                    Text(
                        text = item.title.ifBlank { typeMeta },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }

                if (summaryLine.isNotBlank()) {
                    Text(
                        text = summaryLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // 13A 行末前置标黄警示图标（异常时醒目标黄；正常且可编辑时显示轻量编辑图标）
            if (warnings.isNotEmpty()) {
                val hasError = warnings.any { it.severity == ProposalWarningSeverity.ERROR }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (hasError) MaterialTheme.colorScheme.errorContainer else AmberWarningBg,
                    modifier = Modifier.padding(start = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = "异常提醒",
                            tint = if (hasError) MaterialTheme.colorScheme.error else AmberWarningContent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = shortWarningTag(warnings.first()),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hasError) MaterialTheme.colorScheme.onErrorContainer else AmberWarningContent
                        )
                    }
                }
            } else if (editable) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "微调",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .size(16.dp)
                )
            }
        }

        // 13A 展开具体异常说明（日程撞车名称 / 精确闹钟权限提示 / 未知类型降级说明）
        if (warnings.isNotEmpty()) {
            Column(
                modifier = Modifier.padding(start = 40.dp, end = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                warnings.forEach { w ->
                    val isErr = w.severity == ProposalWarningSeverity.ERROR
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = if (isErr) MaterialTheme.colorScheme.error else AmberWarningContent,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = w.message,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isErr) MaterialTheme.colorScheme.error else AmberWarningContent
                        )
                    }
                }
            }
        }
    }
}

private fun shortWarningTag(warning: ProposalWarning): String = when (warning.code) {
    ProposalWarning.CODE_SCHEDULE_CONFLICT -> "撞车"
    ProposalWarning.CODE_EXACT_ALARM_DENIED -> "闹钟权限"
    ProposalWarning.CODE_PAST_TIME -> "已过期"
    ProposalWarning.CODE_TIMER_BUSY -> "忙"
    ProposalWarning.CODE_UNKNOWN_TYPE -> "仅查看"
    else -> "待完善"
}

private fun isKnownType(type: String): Boolean {
    val t = type.trim().lowercase()
    return t in setOf(
        "ledger", "transaction", "expense", "income", "bill",
        "schedule", "calendar_event", "event", "calendar",
        "todo", "task",
        "focus_session", "focus_log", "focus_record",
        "focus_checkin_goal", "checkin_goal", "focus_goal",
        "focus_chain", "chain_settings", "focus_chain_settings",
        "focus_prepare", "prepare_focus", "focus_start", "start_focus"
    )
}

private fun canonicalCategory(type: String): String = when (type.trim().lowercase()) {
    "ledger", "transaction", "expense", "income", "bill" -> ProposalItem.TYPE_LEDGER
    "schedule", "calendar_event", "event", "calendar" -> ProposalItem.TYPE_SCHEDULE
    "todo", "task" -> ProposalItem.TYPE_TODO
    "focus_session", "focus_log", "focus_record" -> ProposalItem.TYPE_FOCUS_SESSION
    "focus_checkin_goal", "checkin_goal", "focus_goal" -> ProposalItem.TYPE_FOCUS_CHECKIN_GOAL
    "focus_chain", "chain_settings", "focus_chain_settings" -> ProposalItem.TYPE_FOCUS_CHAIN
    "focus_prepare", "prepare_focus", "focus_start", "start_focus" -> ProposalItem.TYPE_FOCUS_PREPARE
    else -> type.trim().lowercase()
}

private fun proposalTypeMeta(type: String): String = when (canonicalCategory(type)) {
    ProposalItem.TYPE_LEDGER -> "记账"
    ProposalItem.TYPE_SCHEDULE -> "日程"
    ProposalItem.TYPE_TODO -> "待办"
    ProposalItem.TYPE_FOCUS_SESSION -> "补录"
    ProposalItem.TYPE_FOCUS_CHECKIN_GOAL -> "打卡"
    ProposalItem.TYPE_FOCUS_CHAIN -> "专注链"
    ProposalItem.TYPE_FOCUS_PREPARE -> "准备专注"
    else -> "其他"
}

private fun formatProposalSummary(item: ProposalItem): String {
    val zone = ZoneId.systemDefault()
    val dtFmt = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.getDefault())
    val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
    return when (canonicalCategory(item.type)) {
        ProposalItem.TYPE_LEDGER -> {
            val parts = mutableListOf<String>()
            val txType = item.payloadString("txType", "tx_type")?.uppercase() ?: "EXPENSE"
            val sign = if (txType == "INCOME") "+" else "-"
            val amount = item.payloadDouble("amount", "price", "value")
                ?: item.payloadLong("amountCents", "amount_cents")?.div(100.0)
            if (amount != null) {
                parts += "${sign}¥${String.format(Locale.US, "%.2f", amount)}"
            }
            item.payloadString("categoryName", "category_name", "category")?.let { parts += it }
            item.payloadString("accountName", "account_name", "account")?.let { parts += it }
            item.payloadEpochMillis(zone, "occurredAt", "occurred_at", "startAt", "start_at", "startMillis", "start_millis")?.let { ms ->
                parts += Instant.ofEpochMilli(ms).atZone(zone).format(dtFmt)
            }
            if (parts.isEmpty()) item.subtitle else parts.joinToString(" · ")
        }

        ProposalItem.TYPE_SCHEDULE -> {
            val parts = mutableListOf<String>()
            val start = item.payloadEpochMillis(zone, "startAt", "start_at", "startMillis", "start_millis", "startTime")
            val end = item.payloadEpochMillis(zone, "endAt", "end_at", "endMillis", "end_millis", "endTime")
            val allDay = item.payloadBoolean("allDay", "all_day") ?: false
            if (start != null) {
                val startZ = Instant.ofEpochMilli(start).atZone(zone)
                parts += if (allDay) {
                    "${startZ.format(DateTimeFormatter.ofPattern("MM-dd"))} 全天"
                } else if (end != null) {
                    val endZ = Instant.ofEpochMilli(end).atZone(zone)
                    "${startZ.format(dtFmt)}–${endZ.format(timeFmt)}"
                } else {
                    startZ.format(dtFmt)
                }
            }
            item.payloadString("location")?.takeIf { it.isNotBlank() }?.let { parts += "@$it" }
            item.payloadInt("reminderOffsetMinutes", "reminder_offset_minutes")?.let { min ->
                parts += if (min == 0) "准时提醒" else "提前${min}分"
            }
            if (parts.isEmpty()) item.subtitle else parts.joinToString(" · ")
        }

        ProposalItem.TYPE_TODO -> {
            val parts = mutableListOf<String>()
            val start = item.payloadEpochMillis(zone, "startAt", "start_at", "startMillis", "start_millis")
            val end = item.payloadEpochMillis(zone, "endAt", "end_at", "endMillis", "end_millis")
            if (start != null) {
                val startZ = Instant.ofEpochMilli(start).atZone(zone)
                parts += if (end != null) {
                    "${startZ.format(dtFmt)}–${Instant.ofEpochMilli(end).atZone(zone).format(timeFmt)}"
                } else {
                    startZ.format(dtFmt)
                }
            }
            val strong = item.payloadBoolean("strongReminderEnabled", "strong_reminder_enabled") ?: false
            if (strong) parts += "强提醒"
            if (parts.isEmpty()) item.subtitle else parts.joinToString(" · ")
        }

        ProposalItem.TYPE_FOCUS_SESSION -> {
            val parts = mutableListOf<String>()
            val mins = item.payloadInt("durationMinutes", "duration_minutes", "minutes")
            if (mins != null) parts += "${mins} 分钟"
            val start = item.payloadEpochMillis(zone, "startAt", "start_at", "startMillis", "start_millis")
            if (start != null) parts += Instant.ofEpochMilli(start).atZone(zone).format(dtFmt)
            val goalNames = item.payload.firstStringList("checkinGoalNames", "checkin_goal_names", "checkinGoalName", "checkin_goal_name")
            if (!goalNames.isNullOrEmpty()) {
                parts += "计入 ${goalNames.joinToString("、")}"
            } else {
                val goalIds = item.payload.firstLongList("checkinGoalIds", "checkin_goal_ids")
                if (!goalIds.isNullOrEmpty()) parts += "计入 ${goalIds.size} 个打卡项"
            }
            if (parts.isEmpty()) item.subtitle else parts.joinToString(" · ")
        }

        ProposalItem.TYPE_FOCUS_CHECKIN_GOAL -> {
            val parts = mutableListOf<String>()
            val target = item.payloadInt("dailyTargetMinutes", "daily_target_minutes", "targetMinutes", "target_minutes")
            if (target != null) parts += "每日目标 ${target} 分钟"
            if (item.isUpdate && item.targetId != null) parts += "#${item.targetId}"
            if (parts.isEmpty()) item.subtitle else parts.joinToString(" · ")
        }

        ProposalItem.TYPE_FOCUS_CHAIN -> {
            val parts = mutableListOf<String>()
            val modeRaw = item.payloadString("defaultMode", "default_mode", "mode")?.uppercase()
            val mins = item.payloadInt("defaultDurationMinutes", "default_duration_minutes", "durationMinutes", "duration_minutes")
            when {
                modeRaw == "STOPWATCH" -> parts += "正计时"
                modeRaw == "POMODORO" && mins != null -> parts += "倒计时 ${mins} 分钟"
                modeRaw == "POMODORO" -> parts += "倒计时"
                mins != null -> parts += "默认 ${mins} 分钟"
            }
            item.payloadString("cue")?.takeIf { it.isNotBlank() }?.let { parts += "提示：$it" }
            if (parts.isEmpty()) item.subtitle else parts.joinToString(" · ")
        }

        ProposalItem.TYPE_FOCUS_PREPARE -> {
            val parts = mutableListOf<String>()
            val intent = parsePrepareIntent(item.payloadString("intent", "actionType", "action_type"))
                ?: FocusPrepareIntent.START_FOCUS
            val rawTrack = parseTimerTrack(item.payloadString("track"))
            val track = if (intent == FocusPrepareIntent.RESERVE) TimerTrack.CHAIN else rawTrack
            parts += when (track) {
                TimerTrack.CHAIN -> "专注链"
                TimerTrack.FREE -> "每日打卡"
                null -> "当前视图"
            }
            parts += when (intent) {
                FocusPrepareIntent.START_FOCUS -> "预填专注"
                FocusPrepareIntent.SCOUT -> "预填侦查"
                FocusPrepareIntent.RESERVE -> "预填预约"
            }
            if (track == TimerTrack.FREE && intent == FocusPrepareIntent.START_FOCUS) {
                val modeRaw = item.payloadString("mode", "freeMode", "free_mode")?.uppercase()
                val mins = item.payloadInt("durationMinutes", "duration_minutes", "focusMinutes", "focus_minutes")
                when {
                    modeRaw == "STOPWATCH" -> parts += "正计时"
                    mins != null -> parts += "${mins} 分钟"
                }
            }
            item.payloadString("linkedTitle", "linked_title")?.takeIf { it.isNotBlank() }?.let { parts += it }
            parts.joinToString(" · ")
        }

        else -> item.subtitle
    }
}

// =====================================================================
// 4A 单行就地微调弹窗（支持记账 / 日程 / 待办 / 专注，确认即落库并触发 13A 重校验）
// =====================================================================

@Composable
fun ProposalEditDialog(
    item: ProposalItem,
    accounts: List<BookAccountEntity>,
    categories: List<BookCategoryEntity>,
    checkinGoals: List<FocusCheckinGoalEntity> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (ProposalItem) -> Unit
) {
    when (canonicalCategory(item.type)) {
        ProposalItem.TYPE_LEDGER -> LedgerEditDialog(item, accounts, categories, onDismiss, onConfirm)
        ProposalItem.TYPE_SCHEDULE -> ScheduleEditDialog(item, onDismiss, onConfirm)
        ProposalItem.TYPE_TODO -> TodoEditDialog(item, onDismiss, onConfirm)
        ProposalItem.TYPE_FOCUS_SESSION -> FocusSessionEditDialog(item, checkinGoals, onDismiss, onConfirm)
        ProposalItem.TYPE_FOCUS_CHECKIN_GOAL -> FocusCheckinGoalEditDialog(item, onDismiss, onConfirm)
        ProposalItem.TYPE_FOCUS_CHAIN -> FocusChainEditDialog(item, checkinGoals, onDismiss, onConfirm)
        ProposalItem.TYPE_FOCUS_PREPARE -> FocusPrepareEditDialog(item, checkinGoals, onDismiss, onConfirm)
        else -> onDismiss()
    }
}

@Composable
private fun LedgerEditDialog(
    item: ProposalItem,
    accounts: List<BookAccountEntity>,
    categories: List<BookCategoryEntity>,
    onDismiss: () -> Unit,
    onConfirm: (ProposalItem) -> Unit
) {
    val initialTxType = if (item.payloadString("txType", "tx_type").equals("INCOME", ignoreCase = true)) {
        "INCOME"
    } else {
        "EXPENSE"
    }
    val initialAmount = item.payloadDouble("amount", "price", "value")
        ?: item.payloadLong("amountCents", "amount_cents")?.div(100.0)
        ?: 0.0

    var txType by remember { mutableStateOf(initialTxType) }
    var merchant by remember { mutableStateOf(item.payloadString("merchant") ?: item.title) }
    var amountText by remember {
        mutableStateOf(if (initialAmount > 0.0) String.format(Locale.US, "%.2f", initialAmount) else "")
    }
    var categoryName by remember {
        mutableStateOf(item.payloadString("categoryName", "category_name", "category").orEmpty())
    }
    var accountName by remember {
        mutableStateOf(item.payloadString("accountName", "account_name", "account").orEmpty())
    }
    var note by remember { mutableStateOf(item.payloadString("note", "notes", "remark").orEmpty()) }
    val zone = remember { ZoneId.systemDefault() }
    var occurredAt by remember {
        mutableStateOf(
            item.payloadEpochMillis(zone, "occurredAt", "occurred_at", "startAt", "start_at", "startMillis", "start_millis")
                ?: System.currentTimeMillis()
        )
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    val matchingCategories = remember(categories, txType) {
        categories.filter { it.kind.equals(txType, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("微调记账提案") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = txType == "EXPENSE",
                        onClick = { txType = "EXPENSE" },
                        label = { Text("支出") }
                    )
                    FilterChip(
                        selected = txType == "INCOME",
                        onClick = { txType = "INCOME" },
                        label = { Text("收入") }
                    )
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it; errorText = null },
                    label = { Text("金额（元）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = merchant,
                    onValueChange = { merchant = it },
                    label = { Text("商户 / 标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (matchingCategories.isNotEmpty()) {
                    Text("分类", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        matchingCategories.forEach { cat ->
                            FilterChip(
                                selected = categoryName.equals(cat.name, ignoreCase = true),
                                onClick = { categoryName = cat.name },
                                label = { Text(cat.name) }
                            )
                        }
                    }
                }

                if (accounts.isNotEmpty()) {
                    Text("账户", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        accounts.forEach { acc ->
                            FilterChip(
                                selected = accountName.equals(acc.name, ignoreCase = true),
                                onClick = { accountName = acc.name },
                                label = { Text(acc.name) }
                            )
                        }
                    }
                }

                DateTimePickerField(
                    label = "时间",
                    epochMillis = occurredAt,
                    onDateTimeChange = { occurredAt = it }
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("备注") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                errorText?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val amt = amountText.trim().toDoubleOrNull()
                    if (amt == null || !amt.isFinite() || amt <= 0.0) {
                        errorText = "请输入正确的金额"
                        return@TextButton
                    }
                    val updated = item.copy(
                        title = merchant.trim().ifBlank { categoryName.ifBlank { "账单" } }
                    ).withPayload {
                        addProperty("txType", txType)
                        addProperty("amount", amt)
                        remove("amountCents")
                        remove("amount_cents")
                        addProperty("merchant", merchant.trim())
                        if (categoryName.isNotBlank()) addProperty("categoryName", categoryName.trim())
                        if (accountName.isNotBlank()) addProperty("accountName", accountName.trim())
                        addProperty("occurredAt", occurredAt)
                        addProperty("note", note.trim())
                    }
                    onConfirm(updated)
                }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun ScheduleEditDialog(
    item: ProposalItem,
    onDismiss: () -> Unit,
    onConfirm: (ProposalItem) -> Unit
) {
    val now = remember { System.currentTimeMillis() }
    val zone = remember { ZoneId.systemDefault() }
    var title by remember { mutableStateOf(item.payloadString("title", "name") ?: item.title) }
    var allDay by remember { mutableStateOf(item.payloadBoolean("allDay", "all_day") ?: false) }
    var startAt by remember {
        mutableStateOf(
            item.payloadEpochMillis(zone, "startAt", "start_at", "startMillis", "start_millis", "startTime") ?: now
        )
    }
    var endAt by remember {
        mutableStateOf(
            item.payloadEpochMillis(zone, "endAt", "end_at", "endMillis", "end_millis", "endTime") ?: (startAt + 3_600_000L)
        )
    }
    var location by remember { mutableStateOf(item.payloadString("location").orEmpty()) }
    var notes by remember { mutableStateOf(item.payloadString("notes", "note", "remark").orEmpty()) }
    var reminderOffset by remember {
        mutableStateOf(item.payloadInt("reminderOffsetMinutes", "reminder_offset_minutes"))
    }
    var strongReminder by remember {
        mutableStateOf(item.payloadBoolean("strongReminderEnabled", "strong_reminder_enabled") ?: false)
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    val reminderChoices = listOf<Pair<String, Int?>>(
        "不提醒" to null,
        "准时" to 0,
        "提前5分" to 5,
        "提前15分" to 15,
        "提前30分" to 30
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("微调日程提案") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; errorText = null },
                    label = { Text("日程标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("全天日程", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = allDay, onCheckedChange = { allDay = it })
                }

                DateTimePickerField(
                    label = "开始时间",
                    epochMillis = startAt,
                    allDay = allDay,
                    onDateTimeChange = {
                        val delta = (endAt - startAt).coerceAtLeast(1_800_000L)
                        startAt = it
                        if (endAt <= it) endAt = it + delta
                        errorText = null
                    }
                )

                DateTimePickerField(
                    label = "结束时间",
                    epochMillis = endAt,
                    allDay = allDay,
                    onDateTimeChange = { endAt = it; errorText = null }
                )

                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("地点") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("提前提醒", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    reminderChoices.forEach { (label, offset) ->
                        FilterChip(
                            selected = reminderOffset == offset,
                            onClick = { reminderOffset = offset },
                            label = { Text(label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("强提醒大卡", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = strongReminder, onCheckedChange = { strongReminder = it })
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("备注") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                errorText?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleanTitle = title.trim()
                    if (cleanTitle.isEmpty()) {
                        errorText = "请填写日程标题"
                        return@TextButton
                    }
                    if (!allDay && endAt <= startAt) {
                        errorText = "结束时间必须晚于开始时间"
                        return@TextButton
                    }
                    val updated = item.copy(title = cleanTitle).withPayload {
                        addProperty("title", cleanTitle)
                        addProperty("allDay", allDay)
                        addProperty("startAt", startAt)
                        addProperty("endAt", endAt)
                        addProperty("location", location.trim())
                        addProperty("notes", notes.trim())
                        remove("reminder_offset_minutes")
                        if (reminderOffset != null) {
                            addProperty("reminderOffsetMinutes", reminderOffset)
                        } else {
                            remove("reminderOffsetMinutes")
                        }
                        addProperty("strongReminderEnabled", strongReminder)
                    }
                    onConfirm(updated)
                }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun TodoEditDialog(
    item: ProposalItem,
    onDismiss: () -> Unit,
    onConfirm: (ProposalItem) -> Unit
) {
    val now = remember { System.currentTimeMillis() }
    val zone = remember { ZoneId.systemDefault() }
    var title by remember { mutableStateOf(item.payloadString("title", "name") ?: item.title) }
    var notes by remember { mutableStateOf(item.payloadString("notes", "note", "remark").orEmpty()) }
    var strategy by remember {
        mutableStateOf(
            item.payloadString("strategy")?.uppercase()?.takeIf {
                it in setOf(
                    TodoEntity.STRATEGY_TIME_POINT,
                    TodoEntity.STRATEGY_WINDOW,
                    TodoEntity.STRATEGY_INTERVAL
                )
            } ?: TodoEntity.STRATEGY_TIME_POINT
        )
    }
    var startAt by remember {
        mutableStateOf(item.payloadEpochMillis(zone, "startAt", "start_at", "startMillis", "start_millis") ?: now)
    }
    var endAt by remember {
        mutableStateOf(
            item.payloadEpochMillis(zone, "endAt", "end_at", "endMillis", "end_millis") ?: (startAt + 3_600_000L)
        )
    }
    var strongReminder by remember {
        mutableStateOf(item.payloadBoolean("strongReminderEnabled", "strong_reminder_enabled") ?: false)
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("微调待办提案") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; errorText = null },
                    label = { Text("待办标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = strategy == TodoEntity.STRATEGY_TIME_POINT,
                        onClick = { strategy = TodoEntity.STRATEGY_TIME_POINT },
                        label = { Text("时间点") }
                    )
                    FilterChip(
                        selected = strategy == TodoEntity.STRATEGY_WINDOW,
                        onClick = { strategy = TodoEntity.STRATEGY_WINDOW },
                        label = { Text("时间段") }
                    )
                    FilterChip(
                        selected = strategy == TodoEntity.STRATEGY_INTERVAL,
                        onClick = { strategy = TodoEntity.STRATEGY_INTERVAL },
                        label = { Text("重复间隔") }
                    )
                }

                DateTimePickerField(
                    label = if (strategy == TodoEntity.STRATEGY_WINDOW) "开始时间" else "提醒时间",
                    epochMillis = startAt,
                    onDateTimeChange = {
                        startAt = it
                        if (endAt <= it) endAt = it + 3_600_000L
                        errorText = null
                    }
                )

                if (strategy == TodoEntity.STRATEGY_WINDOW) {
                    DateTimePickerField(
                        label = "结束时间",
                        epochMillis = endAt,
                        onDateTimeChange = { endAt = it; errorText = null }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("强提醒大卡", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = strongReminder, onCheckedChange = { strongReminder = it })
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("备注") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                errorText?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleanTitle = title.trim()
                    if (cleanTitle.isEmpty()) {
                        errorText = "请填写待办标题"
                        return@TextButton
                    }
                    if (strategy == TodoEntity.STRATEGY_WINDOW && endAt <= startAt) {
                        errorText = "结束时间必须晚于开始时间"
                        return@TextButton
                    }
                    val updated = item.copy(title = cleanTitle).withPayload {
                        addProperty("title", cleanTitle)
                        addProperty("notes", notes.trim())
                        addProperty("strategy", strategy)
                        addProperty("startAt", startAt)
                        if (strategy == TodoEntity.STRATEGY_WINDOW) {
                            addProperty("endAt", endAt)
                        } else {
                            remove("endAt")
                            remove("end_at")
                        }
                        addProperty("strongReminderEnabled", strongReminder)
                    }
                    onConfirm(updated)
                }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}


private fun jsonArrayOfLongs(ids: Collection<Long>): JsonArray =
    JsonArray().apply { ids.distinct().sorted().forEach { add(it) } }

private fun initialSelectedGoalIds(
    item: ProposalItem,
    checkinGoals: List<FocusCheckinGoalEntity>
): Set<Long> {
    val valid = checkinGoals.map { it.id }.toSet()
    val result = linkedSetOf<Long>()
    item.payload.firstLongList("checkinGoalIds", "checkin_goal_ids")?.forEach {
        if (it in valid) result += it
    }
    item.payload.firstStringList(
        "checkinGoalNames", "checkin_goal_names", "checkinGoalName", "checkin_goal_name"
    )?.forEach { name ->
        checkinGoals.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { result += it.id }
    }
    return result
}

private fun parseEditableTimerMode(raw: String?): TimerMode? = when (raw?.trim()?.uppercase()) {
    "POMODORO", "COUNTDOWN", "番茄钟", "倒计时" -> TimerMode.POMODORO
    "STOPWATCH", "COUNTUP", "正计时" -> TimerMode.STOPWATCH
    else -> null
}

@Composable
private fun FocusSessionEditDialog(
    item: ProposalItem,
    checkinGoals: List<FocusCheckinGoalEntity>,
    onDismiss: () -> Unit,
    onConfirm: (ProposalItem) -> Unit
) {
    val zone = remember { ZoneId.systemDefault() }
    val now = remember { System.currentTimeMillis() }
    val initialDuration = remember(item) {
        val explicit = item.payloadInt("durationMinutes", "duration_minutes", "minutes")
            ?: item.payloadLong("durationMillis", "duration_millis")?.let { (it / 60_000L).toInt() }
        if (explicit != null) explicit
        else {
            val s = item.payloadEpochMillis(zone, "startAt", "start_at", "startMillis", "start_millis")
            val e = item.payloadEpochMillis(zone, "endAt", "end_at", "endMillis", "end_millis")
            if (s != null && e != null && e > s) ((e - s) / 60_000L).toInt() else 25
        }
    }
    val initialStart = remember(item, initialDuration) {
        val s = item.payloadEpochMillis(zone, "startAt", "start_at", "startMillis", "start_millis")
        val e = item.payloadEpochMillis(zone, "endAt", "end_at", "endMillis", "end_millis")
        val durMs = initialDuration.coerceAtLeast(1) * 60_000L
        s ?: if (e != null) e - durMs else now - durMs
    }

    var label by remember { mutableStateOf(item.payloadString("label", "title", "name") ?: item.title) }
    var startAt by remember { mutableStateOf(initialStart) }
    var durationText by remember { mutableStateOf(initialDuration.toString()) }
    var selectedGoalIds by remember { mutableStateOf(initialSelectedGoalIds(item, checkinGoals)) }
    var reflection by remember { mutableStateOf(item.payloadString("reflection", "note", "notes").orEmpty()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("微调补录") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("标签 / 标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                DateTimePickerField(
                    label = "开始时间",
                    epochMillis = startAt,
                    onDateTimeChange = { startAt = it; errorText = null }
                )

                OutlinedTextField(
                    value = durationText,
                    onValueChange = { durationText = it; errorText = null },
                    label = { Text("时长（分钟）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (checkinGoals.isNotEmpty()) {
                    Text("计入每日打卡", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        checkinGoals.forEach { goal ->
                            val checked = goal.id in selectedGoalIds
                            FilterChip(
                                selected = checked,
                                onClick = {
                                    selectedGoalIds = if (checked) {
                                        selectedGoalIds - goal.id
                                    } else {
                                        selectedGoalIds + goal.id
                                    }
                                },
                                label = { Text(goal.name) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = reflection,
                    onValueChange = { reflection = it },
                    label = { Text("一句话回想（选填）") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                errorText?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val mins = durationText.trim().toIntOrNull()
                    if (mins == null || mins !in 1..FocusSessionProposalHandler.MAX_MANUAL_MINUTES) {
                        errorText = "时长需在 1–${FocusSessionProposalHandler.MAX_MANUAL_MINUTES} 分钟之间"
                        return@TextButton
                    }
                    if (startAt > System.currentTimeMillis()) {
                        errorText = "开始时间不能晚于当前时间"
                        return@TextButton
                    }
                    val cleanLabel = label.trim()
                    val cleanReflection = reflection.trim()
                    val selectedNames = checkinGoals.filter { it.id in selectedGoalIds }.map { it.name }
                    val updated = item.copy(title = cleanLabel.ifBlank { "专注补录" }).withPayload {
                        listOf(
                            "title", "name", "start_at", "startMillis", "start_millis",
                            "endAt", "end_at", "endMillis", "end_millis",
                            "duration_minutes", "minutes", "durationMillis", "duration_millis",
                            "checkin_goal_ids", "checkin_goal_names", "checkinGoalName", "checkin_goal_name",
                            "note", "notes"
                        ).forEach { remove(it) }
                        if (cleanLabel.isNotEmpty()) addProperty("label", cleanLabel) else remove("label")
                        addProperty("startAt", startAt)
                        addProperty("durationMinutes", mins)
                        add("checkinGoalIds", jsonArrayOfLongs(selectedGoalIds))
                        if (selectedNames.isNotEmpty()) {
                            add("checkinGoalNames", JsonArray().apply { selectedNames.forEach { add(it) } })
                        } else {
                            remove("checkinGoalNames")
                        }
                        if (cleanReflection.isNotEmpty()) addProperty("reflection", cleanReflection)
                        else remove("reflection")
                    }
                    onConfirm(updated)
                }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun FocusCheckinGoalEditDialog(
    item: ProposalItem,
    onDismiss: () -> Unit,
    onConfirm: (ProposalItem) -> Unit
) {
    var name by remember {
        mutableStateOf(item.payloadString("name", "title") ?: if (!item.isUpdate) item.title else "")
    }
    var targetText by remember {
        mutableStateOf(
            item.payloadInt("dailyTargetMinutes", "daily_target_minutes", "targetMinutes", "target_minutes")
                ?.toString()
                .orEmpty()
        )
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("微调打卡项") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorText = null },
                    label = { Text(if (item.isUpdate) "打卡项名称（留空保持）" else "打卡项名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = targetText,
                    onValueChange = { targetText = it; errorText = null },
                    label = { Text("每日目标（分钟）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                errorText?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleanName = name.trim()
                    val targetRaw = targetText.trim()
                    val target = targetRaw.toIntOrNull()
                    if (!item.isUpdate && cleanName.isEmpty()) {
                        errorText = "请填写打卡项名称"
                        return@TextButton
                    }
                    if (targetRaw.isNotEmpty() && (target == null ||
                            target !in FocusCheckinGoalProposalHandler.MIN_TARGET_MINUTES..FocusCheckinGoalProposalHandler.MAX_TARGET_MINUTES)
                    ) {
                        errorText = "每日目标需在 ${FocusCheckinGoalProposalHandler.MIN_TARGET_MINUTES}–${FocusCheckinGoalProposalHandler.MAX_TARGET_MINUTES} 分钟之间"
                        return@TextButton
                    }
                    if (!item.isUpdate && target == null) {
                        errorText = "每日目标需在 ${FocusCheckinGoalProposalHandler.MIN_TARGET_MINUTES}–${FocusCheckinGoalProposalHandler.MAX_TARGET_MINUTES} 分钟之间"
                        return@TextButton
                    }
                    if (item.isUpdate && cleanName.isEmpty() && target == null) {
                        errorText = "请至少填写名称或每日目标"
                        return@TextButton
                    }
                    val updated = item.copy(title = cleanName.ifBlank { item.title.ifBlank { "每日打卡" } }).withPayload {
                        listOf("title", "daily_target_minutes", "targetMinutes", "target_minutes").forEach { remove(it) }
                        if (cleanName.isNotEmpty()) addProperty("name", cleanName) else remove("name")
                        if (target != null) addProperty("dailyTargetMinutes", target) else remove("dailyTargetMinutes")
                    }
                    onConfirm(updated)
                }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun FocusChainEditDialog(
    item: ProposalItem,
    checkinGoals: List<FocusCheckinGoalEntity>,
    onDismiss: () -> Unit,
    onConfirm: (ProposalItem) -> Unit
) {
    val hadCue = remember(item) { item.payload.has("cue") }
    val hadGoals = remember(item) {
        listOf(
            "checkinGoalIds", "checkin_goal_ids",
            "checkinGoalNames", "checkin_goal_names",
            "checkinGoalName", "checkin_goal_name"
        ).any { item.payload.has(it) }
    }

    var name by remember { mutableStateOf(item.payloadString("name", "title").orEmpty()) }
    var cue by remember { mutableStateOf(item.payloadString("cue").orEmpty()) }
    var mode by remember {
        mutableStateOf(parseEditableTimerMode(item.payloadString("defaultMode", "default_mode", "mode")))
    }
    var durationText by remember {
        mutableStateOf(
            item.payloadInt("defaultDurationMinutes", "default_duration_minutes", "durationMinutes", "duration_minutes")
                ?.toString()
                .orEmpty()
        )
    }
    var selectedGoalIds by remember { mutableStateOf(initialSelectedGoalIds(item, checkinGoals)) }
    var goalsTouched by remember { mutableStateOf(hadGoals) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("微调专注链设置") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "仅修改常规设置，不影响主链与预约链计数。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorText = null },
                    label = { Text("专注链名称（留空保持）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = cue,
                    onValueChange = { cue = it; errorText = null },
                    label = { Text("就位提示（选填）") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("默认模式", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = mode == null,
                        onClick = { mode = null; errorText = null },
                        label = { Text("不变") }
                    )
                    FilterChip(
                        selected = mode == TimerMode.POMODORO,
                        onClick = { mode = TimerMode.POMODORO; errorText = null },
                        label = { Text("倒计时") }
                    )
                    FilterChip(
                        selected = mode == TimerMode.STOPWATCH,
                        onClick = { mode = TimerMode.STOPWATCH; errorText = null },
                        label = { Text("正计时") }
                    )
                }

                if (mode != TimerMode.STOPWATCH) {
                    OutlinedTextField(
                        value = durationText,
                        onValueChange = { durationText = it; errorText = null },
                        label = { Text("默认时长（分钟，留空保持）") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (checkinGoals.isNotEmpty()) {
                    Text(
                        text = if (goalsTouched) "计入每日打卡" else "计入每日打卡（点击修改）",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        checkinGoals.forEach { goal ->
                            val checked = goalsTouched && goal.id in selectedGoalIds
                            FilterChip(
                                selected = checked,
                                onClick = {
                                    goalsTouched = true
                                    selectedGoalIds = if (goal.id in selectedGoalIds) {
                                        selectedGoalIds - goal.id
                                    } else {
                                        selectedGoalIds + goal.id
                                    }
                                    errorText = null
                                },
                                label = { Text(goal.name) }
                            )
                        }
                    }
                }

                errorText?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleanName = name.trim()
                    val cleanCue = cue.trim()
                    val includeCue = cleanCue.isNotEmpty() || hadCue
                    val durRaw = if (mode != TimerMode.STOPWATCH) durationText.trim() else ""
                    val mins = durRaw.toIntOrNull()
                    if (durRaw.isNotEmpty() && (mins == null ||
                            mins !in FocusChainProposalHandler.MIN_CHAIN_MINUTES..FocusChainProposalHandler.MAX_CHAIN_MINUTES)
                    ) {
                        errorText = "默认时长需在 ${FocusChainProposalHandler.MIN_CHAIN_MINUTES}–${FocusChainProposalHandler.MAX_CHAIN_MINUTES} 分钟之间"
                        return@TextButton
                    }
                    if (cleanName.isEmpty() && !includeCue && mode == null && mins == null && !goalsTouched) {
                        errorText = "请至少修改一项设置"
                        return@TextButton
                    }
                    val updated = item.copy(
                        action = ProposalItem.ACTION_UPDATE,
                        title = cleanName.ifBlank { item.title.ifBlank { "专注链设置" } }
                    ).withPayload {
                        listOf(
                            "title", "default_mode", "mode",
                            "default_duration_minutes", "durationMinutes", "duration_minutes",
                            "checkin_goal_ids", "checkinGoalNames", "checkin_goal_names",
                            "checkinGoalName", "checkin_goal_name",
                            "mainCount", "main_count", "mainMax", "main_max",
                            "auxCount", "aux_count", "auxMax", "aux_max",
                            "resetCount", "reset_count", "clearChain", "clear_chain"
                        ).forEach { remove(it) }
                        if (cleanName.isNotEmpty()) addProperty("name", cleanName) else remove("name")
                        if (includeCue) addProperty("cue", cleanCue) else remove("cue")
                        if (mode != null) addProperty("defaultMode", mode!!.toEntityMode()) else remove("defaultMode")
                        if (mins != null) addProperty("defaultDurationMinutes", mins) else remove("defaultDurationMinutes")
                        if (goalsTouched) add("checkinGoalIds", jsonArrayOfLongs(selectedGoalIds))
                        else remove("checkinGoalIds")
                    }
                    onConfirm(updated)
                }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun FocusPrepareEditDialog(
    item: ProposalItem,
    checkinGoals: List<FocusCheckinGoalEntity>,
    onDismiss: () -> Unit,
    onConfirm: (ProposalItem) -> Unit
) {
    val initialIntent = remember(item) {
        parsePrepareIntent(item.payloadString("intent", "actionType", "action_type"))
            ?: FocusPrepareIntent.START_FOCUS
    }
    var intent by remember { mutableStateOf(initialIntent) }
    var track by remember {
        mutableStateOf(
            if (initialIntent == FocusPrepareIntent.RESERVE) TimerTrack.CHAIN
            else parseTimerTrack(item.payloadString("track"))
        )
    }
    val initialGoalId = remember(item, checkinGoals) {
        item.payloadLong("checkinGoalId", "checkin_goal_id")
            ?.takeIf { id -> checkinGoals.any { it.id == id } }
            ?: initialSelectedGoalIds(item, checkinGoals).firstOrNull()
    }
    var freeNoCheckin by remember {
        mutableStateOf(item.payloadBoolean("freeNoCheckin", "free_no_checkin") ?: false)
    }
    var selectedGoalId by remember { mutableStateOf(initialGoalId) }
    var mode by remember {
        mutableStateOf(
            parseEditableTimerMode(item.payloadString("mode", "freeMode", "free_mode"))
                ?: TimerMode.POMODORO
        )
    }
    var durationText by remember {
        mutableStateOf(
            item.payloadInt("durationMinutes", "duration_minutes", "focusMinutes", "focus_minutes")
                ?.toString()
                .orEmpty()
        )
    }
    var label by remember { mutableStateOf(item.payloadString("label", "title", "name") ?: item.title) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("微调准备专注") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "仅预填并跳转专注页，不自动开始计时。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text("动作", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = intent == FocusPrepareIntent.START_FOCUS,
                        onClick = { intent = FocusPrepareIntent.START_FOCUS; errorText = null },
                        label = { Text("开始专注") }
                    )
                    FilterChip(
                        selected = intent == FocusPrepareIntent.SCOUT,
                        onClick = { intent = FocusPrepareIntent.SCOUT; errorText = null },
                        label = { Text("侦查") }
                    )
                    FilterChip(
                        selected = intent == FocusPrepareIntent.RESERVE,
                        onClick = {
                            intent = FocusPrepareIntent.RESERVE
                            track = TimerTrack.CHAIN
                            errorText = null
                        },
                        label = { Text("预约") }
                    )
                }

                Text("视图", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = track == null,
                        enabled = intent != FocusPrepareIntent.RESERVE,
                        onClick = { track = null; errorText = null },
                        label = { Text("当前视图") }
                    )
                    FilterChip(
                        selected = track == TimerTrack.CHAIN,
                        onClick = { track = TimerTrack.CHAIN; errorText = null },
                        label = { Text("专注链") }
                    )
                    FilterChip(
                        selected = track == TimerTrack.FREE,
                        enabled = intent != FocusPrepareIntent.RESERVE,
                        onClick = { track = TimerTrack.FREE; errorText = null },
                        label = { Text("每日打卡") }
                    )
                }

                if (track == TimerTrack.FREE && intent != FocusPrepareIntent.RESERVE) {
                    if (checkinGoals.isNotEmpty()) {
                        Text("计入打卡", style = MaterialTheme.typography.labelMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = freeNoCheckin,
                                onClick = {
                                    freeNoCheckin = true
                                    selectedGoalId = null
                                },
                                label = { Text("不计入") }
                            )
                            checkinGoals.forEach { goal ->
                                FilterChip(
                                    selected = !freeNoCheckin && selectedGoalId == goal.id,
                                    onClick = {
                                        freeNoCheckin = false
                                        selectedGoalId = goal.id
                                    },
                                    label = { Text(goal.name) }
                                )
                            }
                        }
                    }

                    if (intent == FocusPrepareIntent.START_FOCUS) {
                        Text("计时模式", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = mode == TimerMode.POMODORO,
                                onClick = { mode = TimerMode.POMODORO; errorText = null },
                                label = { Text("番茄钟") }
                            )
                            FilterChip(
                                selected = mode == TimerMode.STOPWATCH,
                                onClick = { mode = TimerMode.STOPWATCH; errorText = null },
                                label = { Text("正计时") }
                            )
                        }

                        if (mode == TimerMode.POMODORO) {
                            OutlinedTextField(
                                value = durationText,
                                onValueChange = { durationText = it; errorText = null },
                                label = { Text("专注时长（分钟，留空保持）") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("标签（选填）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                errorText?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val effectiveTrack = if (intent == FocusPrepareIntent.RESERVE) TimerTrack.CHAIN else track
                    val useFreeDuration = effectiveTrack == TimerTrack.FREE &&
                        intent == FocusPrepareIntent.START_FOCUS &&
                        mode == TimerMode.POMODORO
                    val durRaw = if (useFreeDuration) durationText.trim() else ""
                    val mins = durRaw.toIntOrNull()
                    if (durRaw.isNotEmpty() && (mins == null || mins !in 1..240)) {
                        errorText = "专注时长需在 1–240 分钟之间"
                        return@TextButton
                    }
                    val cleanLabel = label.trim()
                    val goalName = checkinGoals.firstOrNull { it.id == selectedGoalId }?.name
                    val updated = item.copy(title = cleanLabel.ifBlank { "准备专注" }).withPayload {
                        listOf(
                            "actionType", "action_type", "title", "name",
                            "checkin_goal_id", "checkinGoalIds", "checkin_goal_ids",
                            "checkinGoalNames", "checkin_goal_names", "checkin_goal_name",
                            "free_no_checkin", "freeMode", "free_mode",
                            "duration_minutes", "focusMinutes", "focus_minutes"
                        ).forEach { remove(it) }
                        addProperty("intent", intent.name)
                        if (effectiveTrack != null) addProperty("track", effectiveTrack.name) else remove("track")
                        if (cleanLabel.isNotEmpty()) addProperty("label", cleanLabel) else remove("label")
                        if (effectiveTrack == TimerTrack.FREE) {
                            addProperty("freeNoCheckin", freeNoCheckin)
                            if (!freeNoCheckin && selectedGoalId != null) {
                                addProperty("checkinGoalId", selectedGoalId)
                                if (goalName != null) addProperty("checkinGoalName", goalName)
                                else remove("checkinGoalName")
                            } else {
                                remove("checkinGoalId")
                                remove("checkinGoalName")
                            }
                            if (intent == FocusPrepareIntent.START_FOCUS) {
                                addProperty("mode", mode.toEntityMode())
                                if (mode == TimerMode.POMODORO && mins != null) {
                                    addProperty("durationMinutes", mins)
                                } else {
                                    remove("durationMinutes")
                                }
                            } else {
                                remove("mode")
                                remove("durationMinutes")
                            }
                        } else {
                            remove("freeNoCheckin")
                            remove("checkinGoalId")
                            remove("checkinGoalName")
                            remove("mode")
                            remove("durationMinutes")
                        }
                    }
                    onConfirm(updated)
                }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
