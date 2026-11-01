package com.example.focusreminder.notifications.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.focusreminder.bookkeeping.importing.BillParser
import com.example.focusreminder.core.database.BookCategoryEntity
import com.example.focusreminder.core.database.PaymentDraftEntity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun DraftEditorDialog(
    draft: PaymentDraftEntity,
    categories: List<BookCategoryEntity>,
    viewModel: NotificationDraftViewModel,
    onDismiss: () -> Unit
) {
    val zone = remember { ZoneId.systemDefault() }
    var typeHint by remember(draft.id) {
        mutableStateOf(
            when (draft.typeHint) {
                "INCOME", "REFUND" -> draft.typeHint
                else -> "EXPENSE"
            }
        )
    }
    var amountText by remember(draft.id) { mutableStateOf(money(draft.amountCents)) }
    var merchant by remember(draft.id) { mutableStateOf(draft.merchant) }
    var timeText by remember(draft.id) {
        mutableStateOf(
            Instant.ofEpochMilli(draft.occurredAt)
                .atZone(zone)
                .format(TIME_FORMAT)
        )
    }
    var accountType by remember(draft.id) { mutableStateOf(draft.accountType) }
    var categoryName by remember(draft.id) { mutableStateOf(draft.categoryName) }
    var note by remember(draft.id) { mutableStateOf(draft.note ?: "") }
    var error by remember { mutableStateOf<String?>(null) }

    val kind = if (typeHint == "INCOME" || typeHint == "REFUND") "INCOME" else "EXPENSE"
    val visibleCategories = categories.filter { it.kind == kind }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.9f),
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp
        ) {
            Column(Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "编辑支付草稿",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                "原始通知",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                draft.rawText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 4
                            )
                        }
                    }

                    Text("类型", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "EXPENSE" to "支出",
                            "INCOME" to "收入",
                            "REFUND" to "退款"
                        ).forEach { (value, label) ->
                            FilterChip(
                                selected = typeHint == value,
                                onClick = {
                                    typeHint = value
                                    val newKind = if (value == "INCOME" || value == "REFUND") {
                                        "INCOME"
                                    } else {
                                        "EXPENSE"
                                    }
                                    categoryName = when {
                                        value == "REFUND" -> "退款"
                                        categoryName != null && categories.none {
                                            it.kind == newKind && it.name == categoryName
                                        } -> null
                                        else -> categoryName
                                    }
                                },
                                label = { Text(label) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("金额（元）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = merchant,
                        onValueChange = { merchant = it },
                        label = { Text("商户") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = timeText,
                        onValueChange = { timeText = it },
                        label = { Text("交易时间（yyyy-MM-dd HH:mm:ss）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("账户", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            null to "默认",
                            "WECHAT" to "微信",
                            "ALIPAY" to "支付宝",
                            "BANK" to "银行卡",
                            "CASH" to "现金",
                            "CAMPUS_CARD" to "校园卡"
                        ).forEach { (value, label) ->
                            FilterChip(
                                selected = accountType == value,
                                onClick = { accountType = value },
                                label = { Text(label) }
                            )
                        }
                    }

                    Text("分类", style = MaterialTheme.typography.titleSmall)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = categoryName == null,
                            onClick = { categoryName = null },
                            label = { Text("无分类") }
                        )
                        visibleCategories.forEach { category ->
                            FilterChip(
                                selected = categoryName == category.name,
                                onClick = { categoryName = category.name },
                                label = { Text(category.name) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("备注（可空）") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        "保存后会标记为「已修改」，批量确认会跳过该草稿。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    error?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                HorizontalDivider()
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                            Text("取消")
                        }
                        Button(
                            onClick = {
                                error = null
                                val cents = BillParser.parseAmountCents(amountText)
                                if (cents == null || cents <= 0L) {
                                    error = "请输入有效金额"
                                    return@Button
                                }
                                if (merchant.isBlank()) {
                                    error = "请输入商户"
                                    return@Button
                                }
                                val occurredAt = BillParser.parseTime(timeText, zone)
                                if (occurredAt == null) {
                                    error = "时间格式应为 yyyy-MM-dd HH:mm:ss"
                                    return@Button
                                }
                                val save = { confirm: Boolean ->
                                    viewModel.saveDraft(
                                        id = draft.id,
                                        typeHint = typeHint,
                                        amountCents = cents,
                                        merchant = merchant.trim(),
                                        occurredAt = occurredAt,
                                        accountType = accountType,
                                        categoryName = categoryName,
                                        note = note.trim().ifBlank { null },
                                        confirm = confirm
                                    )
                                    onDismiss()
                                }
                                save(false)
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("保存草稿") }
                    }
                    Button(
                        onClick = {
                            error = null
                            val cents = BillParser.parseAmountCents(amountText)
                            if (cents == null || cents <= 0L) {
                                error = "请输入有效金额"
                                return@Button
                            }
                            if (merchant.isBlank()) {
                                error = "请输入商户"
                                return@Button
                            }
                            val occurredAt = BillParser.parseTime(timeText, zone)
                            if (occurredAt == null) {
                                error = "时间格式应为 yyyy-MM-dd HH:mm:ss"
                                return@Button
                            }
                            viewModel.saveDraft(
                                id = draft.id,
                                typeHint = typeHint,
                                amountCents = cents,
                                merchant = merchant.trim(),
                                occurredAt = occurredAt,
                                accountType = accountType,
                                categoryName = categoryName,
                                note = note.trim().ifBlank { null },
                                confirm = true
                            )
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("保存并记账") }
                }
            }
        }
    }
}

private fun money(cents: Long): String =
    String.format(Locale.getDefault(), "%.2f", cents / 100.0)

private val TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
