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
import com.example.focusreminder.core.database.TodoEntity
import com.example.focusreminder.core.ui.DateTimePickerField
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
    modifier: Modifier = Modifier
) {
    val isPending = status == ProposalCardStatus.PENDING
    val isCommitted = status == ProposalCardStatus.COMMITTED
    val isSuperseded = status == ProposalCardStatus.SUPERSEDED
    val isLocked = !isPending

    var editingItem by remember { mutableStateOf<ProposalItem?>(null) }

    val selectedCommitableCount = remember(envelope.proposals, validations) {
        envelope.proposals.count { item ->
            val validation = validations[item.id]
            val supported = validation?.canCommit ?: isKnownType(item.type)
            item.selected && supported
        }
    }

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
                                Text("写入中…")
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
    ProposalWarning.CODE_UNKNOWN_TYPE -> "仅查看"
    else -> "待完善"
}

private fun isKnownType(type: String): Boolean {
    val t = type.trim().lowercase()
    return t in setOf(
        "ledger", "transaction", "expense", "income", "bill",
        "schedule", "calendar_event", "event", "calendar",
        "todo", "task"
    )
}

private fun canonicalCategory(type: String): String = when (type.trim().lowercase()) {
    "ledger", "transaction", "expense", "income", "bill" -> ProposalItem.TYPE_LEDGER
    "schedule", "calendar_event", "event", "calendar" -> ProposalItem.TYPE_SCHEDULE
    "todo", "task" -> ProposalItem.TYPE_TODO
    else -> type.trim().lowercase()
}

private fun proposalTypeMeta(type: String): String = when (canonicalCategory(type)) {
    ProposalItem.TYPE_LEDGER -> "记账"
    ProposalItem.TYPE_SCHEDULE -> "日程"
    ProposalItem.TYPE_TODO -> "待办"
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

        else -> item.subtitle
    }
}

// =====================================================================
// 4A 单行就地微调弹窗（支持记账 / 日程 / 待办，确认即落库并触发 13A 重校验）
// =====================================================================

@Composable
fun ProposalEditDialog(
    item: ProposalItem,
    accounts: List<BookAccountEntity>,
    categories: List<BookCategoryEntity>,
    onDismiss: () -> Unit,
    onConfirm: (ProposalItem) -> Unit
) {
    when (canonicalCategory(item.type)) {
        ProposalItem.TYPE_LEDGER -> LedgerEditDialog(item, accounts, categories, onDismiss, onConfirm)
        ProposalItem.TYPE_SCHEDULE -> ScheduleEditDialog(item, onDismiss, onConfirm)
        ProposalItem.TYPE_TODO -> TodoEditDialog(item, onDismiss, onConfirm)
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
