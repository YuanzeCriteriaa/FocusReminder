package com.example.focusreminder.focustimer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.focusreminder.core.ui.ChartBarPopup
import com.example.focusreminder.core.ui.CollapsibleCard
import com.example.focusreminder.focus.stats.FocusStatsViewModel
import com.example.focusreminder.focustimer.data.FocusTimerDailyTotal
import com.example.focusreminder.focustimer.data.FocusTimerLabelTotal
import com.example.focusreminder.focustimer.data.FocusTimerStatsData
import java.util.Locale

/**
 * 统计页「专注」视图的三张折叠卡（v2.15.0）：
 * 总览 / 每日专注时长 / 标签与事项分布，与「监控」统计完全分轨。
 */
@Composable
fun FocusTimerStatsContent(
    data: FocusTimerStatsData,
    expandedSections: Set<String>,
    onToggleSection: (String) -> Unit,
    statsViewModel: FocusStatsViewModel
) {
    val overviewSummary = if (data.completedCount == 0) {
        "暂无已完成记录"
    } else {
        "总时长 ${statsViewModel.formatDuration(data.totalMillis)} · 完成 ${data.completedCount} 次"
    }
    val peakMillis = data.dailyTotals.maxOfOrNull { it.millis } ?: 0L
    val avgMillis = if (data.dayCount > 0) data.totalMillis / data.dayCount else 0L
    val dailySummary = if (peakMillis <= 0L) {
        null
    } else {
        "日均 ${statsViewModel.formatDuration(avgMillis)} · 峰值 ${statsViewModel.formatDuration(peakMillis)}"
    }
    val labelSummary = data.labelTotals.firstOrNull()?.let {
        "最多：${it.title} ${statsViewModel.formatDuration(it.millis)}"
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CollapsibleCard(
            title = "总览",
            expanded = "focus_overview" in expandedSections,
            onToggle = { onToggleSection("focus_overview") },
            summary = overviewSummary
        ) {
            FocusOverviewBody(data, avgMillis, statsViewModel)
        }
        CollapsibleCard(
            title = "每日专注时长",
            expanded = "focus_daily" in expandedSections,
            onToggle = { onToggleSection("focus_daily") },
            summary = dailySummary
        ) {
            FocusDailyChartBody(data.dailyTotals, statsViewModel)
        }
        CollapsibleCard(
            title = "标签与事项分布",
            expanded = "focus_labels" in expandedSections,
            onToggle = { onToggleSection("focus_labels") },
            summary = labelSummary
        ) {
            FocusLabelRankingBody(data.labelTotals, statsViewModel)
        }
    }
}

@Composable
private fun FocusOverviewBody(
    data: FocusTimerStatsData,
    avgMillis: Long,
    viewModel: FocusStatsViewModel
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            FocusStatMetric("总时长", viewModel.formatDuration(data.totalMillis))
            FocusStatMetric("完成次数", "${data.completedCount} 次")
            FocusStatMetric("分类数", "${data.labelTotals.size} 项")
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "日均 ${viewModel.formatDuration(avgMillis)}",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "昨日 ${viewModel.formatDuration(data.yesterdayMillis)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val delta = if (data.yesterdayMillis > 0L && data.todayMillis > 0L) {
            (data.todayMillis - data.yesterdayMillis).toFloat() /
                data.yesterdayMillis.toFloat() * 100f
        } else {
            null
        }
        val deltaText = when {
            delta != null -> {
                val prefix = if (delta >= 0f) "+" else ""
                "今日较昨日 ${prefix}${String.format(Locale.getDefault(), "%.0f", delta)}%"
            }
            data.todayMillis > 0L -> "昨日无记录"
            data.yesterdayMillis > 0L -> "今日暂无记录"
            else -> ""
        }
        if (deltaText.isNotEmpty()) {
            Text(
                deltaText,
                style = MaterialTheme.typography.bodySmall,
                color = if (delta != null && delta > 0f) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
        Text(
            "当前连续专注 ${data.currentStreakDays} 天",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            "仅计已完成与补录记录，不含放弃与休息；多打卡项按条去重。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun FocusStatMetric(label: String, value: String) {
    Column {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun FocusDailyChartBody(
    dailyTotals: List<FocusTimerDailyTotal>,
    viewModel: FocusStatsViewModel
) {
    var selectedDay by remember(dailyTotals) { mutableStateOf<FocusTimerDailyTotal?>(null) }
    val maxMillis = dailyTotals.maxOfOrNull { it.millis } ?: 0L
    if (maxMillis <= 0L) {
        Text(
            "此范围内还没有专注记录",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
        ) {
            Column(
                modifier = Modifier
                    .width(50.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    viewModel.formatAxisDuration(maxMillis),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    viewModel.formatAxisDuration(maxMillis / 2),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "0",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    repeat(3) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    dailyTotals.forEach { day ->
                        val fraction = day.millis.toFloat() / maxMillis.toFloat()
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(fraction.coerceIn(0.02f, 1f))
                                .clickable(enabled = day.millis > 0L) { selectedDay = day }
                                .background(
                                    MaterialTheme.colorScheme.primary,
                                    RoundedCornerShape(3.dp)
                                )
                                .then(
                                    if (selectedDay?.date == day.date) {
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
                            if (selectedDay?.date == day.date) {
                                ChartBarPopup(
                                    title = viewModel.formatDate(day.date),
                                    detail = "${viewModel.formatDuration(day.millis)} · ${day.count} 次",
                                    onDismiss = { selectedDay = null }
                                )
                            }
                        }
                    }
                }
            }
        }
        if (dailyTotals.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    viewModel.formatDay(dailyTotals.first().date),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (dailyTotals.size > 10) {
                    Text(
                        viewModel.formatDay(dailyTotals[dailyTotals.size / 2].date),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    viewModel.formatDay(dailyTotals.last().date),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun FocusLabelRankingBody(
    labelTotals: List<FocusTimerLabelTotal>,
    viewModel: FocusStatsViewModel
) {
    if (labelTotals.isEmpty()) {
        Text(
            "还没有可统计的标签或事项",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    val maxMillis = labelTotals.maxOfOrNull { it.millis } ?: 0L
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        labelTotals.take(12).forEach { item ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "${viewModel.formatDuration(item.millis)} · ${item.count} 次",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LinearProgressIndicator(
                    progress = {
                        if (maxMillis > 0L) item.millis.toFloat() / maxMillis.toFloat() else 0f
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }
    }
}
