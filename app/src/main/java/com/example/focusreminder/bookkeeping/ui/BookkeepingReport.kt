package com.example.focusreminder.bookkeeping.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.focusreminder.core.ui.ChartBarPopup
import java.time.LocalDate

@Composable
fun BookkeepingReportContent(
    state: BookkeepingUiState,
    viewModel: BookkeepingViewModel
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { viewModel.changeMonth(-1) }) { Text("‹") }
            Text(
                viewModel.formatMonth(state.month),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center
            )
            TextButton(onClick = { viewModel.changeMonth(1) }) { Text("›") }
        }

        Card(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ReportMoney("净支出", state.netExpenseCents, Color(0xFFE53935), viewModel)
                ReportMoney("收入", state.incomeCents, Color(0xFF2E7D32), viewModel)
                ReportMoney(
                    "结余",
                    state.balanceCents,
                    MaterialTheme.colorScheme.onSurface,
                    viewModel
                )
            }
        }

        if (state.transactions.isEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Text("这个月还没有流水", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "去「记账」页记一笔后，这里会显示分类占比、趋势和预算进度。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return@Column
        }

        PendingRefundsCard(state, viewModel)
        CategoryShareCard(state, viewModel)
        DailyExpenseCard(state, viewModel)
        BudgetReportCard(state, viewModel)
    }
}

@Composable
private fun ReportMoney(
    label: String,
    cents: Long,
    color: Color,
    viewModel: BookkeepingViewModel
) {
    Column {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            "¥${viewModel.formatMoney(cents)}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
    }
}

@Composable
private fun PendingRefundsCard(state: BookkeepingUiState, viewModel: BookkeepingViewModel) {
    val pending = state.transactions.filter {
        it.type == "INCOME" && it.matchStatus == "PENDING"
    }
    if (pending.isEmpty()) return

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "待匹配退款（${pending.size}）",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                "这些退款暂时找不到原支出，报表未做冲减。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            pending.take(5).forEach { refund ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            refund.merchant,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1
                        )
                        Text(
                            java.time.Instant.ofEpochMilli(refund.occurredAt)
                                .atZone(java.time.ZoneId.systemDefault())
                                .format(
                                    java.time.format.DateTimeFormatter.ofPattern(
                                        "M-d HH:mm",
                                        java.util.Locale.getDefault()
                                    )
                                ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        "+¥${viewModel.formatMoney(refund.amountCents)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF2E7D32)
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryShareCard(state: BookkeepingUiState, viewModel: BookkeepingViewModel) {
    val total = state.netExpenseCents
    val rows = state.netExpenseByCategory
        .filterValues { it > 0L }
        .map { (categoryId, cents) -> viewModel.categoryName(categoryId) to cents }
        .sortedByDescending { it.second }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("分类支出", style = MaterialTheme.typography.titleMedium)
            if (total <= 0L) {
                Text(
                    "这个月没有支出",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }
            rows.forEach { (name, cents) ->
                val fraction = cents.toFloat() / total.toFloat()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        name,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "¥${viewModel.formatMoney(cents)} · ${(fraction * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LinearProgressIndicator(
                    progress = { fraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DailyExpenseCard(state: BookkeepingUiState, viewModel: BookkeepingViewModel) {
    val groups = state.dayGroups.sortedBy { it.date }
    val maxExpense = groups.maxOfOrNull { state.netExpenseByDay[it.date] ?: 0L } ?: 0L
    var selectedDay by remember { mutableStateOf<LocalDate?>(null) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("每日支出", style = MaterialTheme.typography.titleMedium)
            if (maxExpense <= 0L) {
                Text(
                    "这个月没有支出",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxHeight(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    groups.forEach { group ->
                        val dayExpense = state.netExpenseByDay[group.date] ?: 0L
                        if (dayExpense <= 0L) return@forEach
                        val fraction = dayExpense.toFloat() / maxExpense.toFloat()
                        Box(
                            modifier = Modifier
                                .width(18.dp)
                                .fillMaxHeight(fraction.coerceIn(0.02f, 1f))
                                .background(
                                    MaterialTheme.colorScheme.primary,
                                    RoundedCornerShape(3.dp)
                                )
                                .clickable { selectedDay = group.date }
                                .then(
                                    if (selectedDay == group.date) {
                                        Modifier.border(
                                            2.dp,
                                            MaterialTheme.colorScheme.onSurface,
                                            RoundedCornerShape(3.dp)
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                        ) {
                            if (selectedDay == group.date) {
                                ChartBarPopup(
                                    title = viewModel.formatDate(group.date),
                                    detail = "支出 ¥${viewModel.formatMoney(dayExpense)}",
                                    onDismiss = { selectedDay = null }
                                )
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    viewModel.formatDate(groups.first().date),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    viewModel.formatDate(groups.last().date),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun BudgetReportCard(state: BookkeepingUiState, viewModel: BookkeepingViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("预算进度", style = MaterialTheme.typography.titleMedium)
            if (state.totalBudgetCents <= 0L) {
                Text(
                    "还没有设置本月预算",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LinearProgressIndicator(
                    progress = { state.totalBudgetProgress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp),
                    color = when {
                        state.totalBudgetProgress >= 1f -> Color(0xFFE53935)
                        state.totalBudgetProgress >= 0.8f -> Color(0xFFF9A825)
                        else -> MaterialTheme.colorScheme.primary
                    },
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Text(
                    "已用 ¥${viewModel.formatMoney(state.netExpenseCents)} / ¥${viewModel.formatMoney(state.totalBudgetCents)}" +
                        "（${(state.totalBudgetProgress * 100).toInt()}%）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.categoryBudgetRows.isNotEmpty()) {
                HorizontalDivider()
                state.categoryBudgetRows.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            row.category.name,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "¥${viewModel.formatMoney(row.spentCents)} / ¥${viewModel.formatMoney(row.limitCents)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (row.progress >= 1f) Color(0xFFE53935)
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = { row.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp),
                        color = if (row.progress >= 1f) Color(0xFFE53935)
                        else MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }
        }
    }
}
