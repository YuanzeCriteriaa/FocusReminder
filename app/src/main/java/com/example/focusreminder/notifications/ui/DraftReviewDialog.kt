package com.example.focusreminder.notifications.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.focusreminder.core.database.PaymentDraftEntity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun DraftReviewDialog(
    viewModel: NotificationDraftViewModel,
    onDismiss: () -> Unit
) {
    val drafts by viewModel.pending.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editingDraft by remember { mutableStateOf<PaymentDraftEntity?>(null) }

    LaunchedEffect(message) {
        message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.clearMessage()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.9f),
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, top = 16.dp, end = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "支付草稿",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
                HorizontalDivider()

                if (drafts.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("没有待确认的草稿")
                            Text(
                                "开启「自动生成记账草稿」后，微信/支付宝支付通知会出现在这里。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(onClick = onDismiss) { Text("完成") }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${drafts.size} 笔待确认",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = viewModel::ignoreAll) { Text("全部忽略") }
                        TextButton(onClick = viewModel::confirmAll) { Text("全部确认") }
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(drafts, key = { it.id }) { draft ->
                            DraftRow(
                                draft = draft,
                                onConfirm = { viewModel.confirm(draft.id) },
                                onEdit = { editingDraft = draft },
                                onIgnore = { viewModel.ignore(draft.id) }
                            )
                        }
                    }

                    Text(
                        "确认时按通知金额、商户和时间记账；与已有流水相同会自动去重。" +
                            "编辑过的草稿会标记为「已修改」，全部确认时会跳过。原始通知文本 24 小时后清理。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }

    editingDraft?.let { draft ->
        DraftEditorDialog(
            draft = draft,
            categories = categories,
            viewModel = viewModel,
            onDismiss = { editingDraft = null }
        )
    }
}

@Composable
private fun DraftRow(
    draft: PaymentDraftEntity,
    onConfirm: () -> Unit,
    onEdit: () -> Unit,
    onIgnore: () -> Unit
) {
    val isIncome = draft.typeHint == "INCOME" || draft.typeHint == "REFUND"
    val color = if (isIncome) Color(0xFF2E7D32) else Color(0xFFE53935)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        draft.merchant,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        buildString {
                            append(typeLabel(draft.typeHint))
                            append(" · ")
                            append(timeLabel(draft.occurredAt))
                            append(" · ")
                            append(draft.categoryName ?: "未分类")
                            append(" · ")
                            append(accountLabel(draft.accountType))
                            if (draft.edited) append(" · 已修改")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (draft.edited) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                Text(
                    (if (isIncome) "+" else "-") + "¥" + money(draft.amountCents),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = color
                )
            }
            Text(
                draft.rawText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onIgnore) { Text("忽略") }
                TextButton(onClick = onEdit) { Text("编辑") }
                Button(onClick = onConfirm) { Text("确认记账") }
            }
        }
    }
}

private fun typeLabel(type: String): String = when (type) {
    "INCOME" -> "收入"
    "REFUND" -> "退款"
    "TRANSFER" -> "转账"
    else -> "支出"
}

private fun accountLabel(type: String?): String = when (type) {
    "WECHAT" -> "微信"
    "ALIPAY" -> "支付宝"
    "BANK" -> "银行卡"
    "CASH" -> "现金"
    "CAMPUS_CARD" -> "校园卡"
    else -> "默认账户"
}

private fun money(cents: Long): String =
    String.format(Locale.getDefault(), "%.2f", cents / 100.0)

private fun timeLabel(epochMillis: Long): String =
    Instant.ofEpochMilli(epochMillis)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("M-d HH:mm", Locale.getDefault()))
