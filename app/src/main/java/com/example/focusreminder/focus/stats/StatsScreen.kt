package com.example.focusreminder.focus.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.focusreminder.focus.data.AppTotal
import com.example.focusreminder.focus.data.DailyTotal
import com.example.focusreminder.focus.data.FocusStatsData
import com.example.focusreminder.focus.data.HeatCell
import com.example.focusreminder.focus.data.SessionRow

@Composable
fun StatsScreen(
    viewModel: FocusStatsViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var module by remember { mutableStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text("统计", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "专注时长与使用趋势",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = module == 0,
                    onClick = { module = 0 },
                    label = { Text("专注") }
                )
                FilterChip(
                    selected = module == 1,
                    onClick = { module = 1 },
                    label = { Text("记账") }
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = viewModel::refresh) { Text("刷新") }
            }
        }

        if (module == 1) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp)) {
                        Text("记账统计", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "将在阶段 3 接入：月度收支、分类占比、趋势与预算进度。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            return@LazyColumn
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatsRange.values().forEach { range ->
                    FilterChip(
                        selected = state.range == range,
                        onClick = { viewModel.setRange(range) },
                        label = { Text(range.label) }
                    )
                }
            }
        }

        when {
            state.loading -> item { LoadingCard() }

            state.error != null -> item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp)) {
                        Text("统计数据加载失败", style = MaterialTheme.typography.titleSmall)
                        Text(
                            state.error ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            else -> {
                item {
                    SummaryCard(
                        data = state.data,
                        previousTotalMillis = state.previousTotalMillis,
                        previousRangeLabel = state.previousRangeLabel,
                        viewModel = viewModel
                    )
                }
                item { DailyTrendCard(state.data, viewModel) }
                item { AppRankingCard(state.data.appTotals, viewModel) }
                item { HeatmapCard(state.data.heatmap) }
                item { SessionListCard(state.data.sessions, viewModel) }
                if (state.data.hasSystemData) {
                    item {
                        Text(
                            "部分日期没有本地会话记录，使用系统使用记录回填，仅参与日汇总。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingCard() {
    Card(Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
    }
}

@Composable
private fun SummaryCard(
    data: FocusStatsData,
    previousTotalMillis: Long,
    previousRangeLabel: String,
    viewModel: FocusStatsViewModel
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("总览", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatItem("总时长", viewModel.formatDuration(data.totalMillis))
                StatItem("会话", "${data.sessionCount} 次")
                StatItem("应用", "${data.appTotals.size} 个")
            }
            if (previousTotalMillis > 0L) {
                val delta = (data.totalMillis - previousTotalMillis).toFloat() /
                    previousTotalMillis.toFloat() * 100f
                val prefix = if (delta >= 0f) "+" else ""
                Text(
                    "较上期（$previousRangeLabel）${prefix}${String.format(java.util.Locale.getDefault(), "%.0f", delta)}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (delta > 0f) MaterialTheme.colorScheme.error else Color(0xFF2E7D32)
                )
            } else if (data.totalMillis > 0L) {
                Text(
                    "上期无记录",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StatItem(label: String, value: String) {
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
private fun DailyTrendCard(data: FocusStatsData, viewModel: FocusStatsViewModel) {
    val maxMillis = data.dailyTotals.maxOfOrNull { it.millis } ?: 0L
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("每日时长", style = MaterialTheme.typography.titleMedium)
            if (maxMillis <= 0L) {
                EmptyText("这个范围内还没有使用记录")
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        data.dailyTotals.forEach { day ->
                            val fraction = day.millis.toFloat() / maxMillis.toFloat()
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(fraction.coerceIn(0.02f, 1f))
                                    .background(
                                        if (day.fromSystem) {
                                            MaterialTheme.colorScheme.tertiary
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                        RoundedCornerShape(3.dp)
                                    )
                            )
                        }
                    }
                }
                if (data.dailyTotals.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            viewModel.formatDay(data.dailyTotals.first().date),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            viewModel.formatDay(data.dailyTotals.last().date),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppRankingCard(appTotals: List<AppTotal>, viewModel: FocusStatsViewModel) {
    val maxMillis = appTotals.maxOfOrNull { it.millis } ?: 0L
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("应用排行", style = MaterialTheme.typography.titleMedium)
            if (appTotals.isEmpty()) {
                EmptyText("还没有可统计的应用")
            } else {
                appTotals.take(10).forEach { app ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                app.label,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                viewModel.formatDuration(app.millis),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        LinearProgressIndicator(
                            progress = {
                                if (maxMillis > 0) {
                                    app.millis.toFloat() / maxMillis.toFloat()
                                } else {
                                    0f
                                }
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
    }
}

@Composable
private fun HeatmapCard(heatmap: List<HeatCell>) {
    val maxMillis = heatmap.maxOfOrNull { it.millis } ?: 0L
    val values = heatmap.associateBy { it.dayOfWeek to it.hour }
    val dayNames = listOf("一", "二", "三", "四", "五", "六", "日")

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("时段分布", style = MaterialTheme.typography.titleMedium)
            if (maxMillis <= 0L) {
                EmptyText("还没有本地会话记录")
            } else {
                for (day in 1..7) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            dayNames[day - 1],
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.width(20.dp)
                        )
                        Row(modifier = Modifier.weight(1f)) {
                            for (hour in 0..23) {
                                val millis = values[day to hour]?.millis ?: 0L
                                val alpha = if (maxMillis > 0) {
                                    (millis.toFloat() / maxMillis.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(16.dp)
                                        .padding(1.dp)
                                        .background(
                                            if (alpha > 0f) {
                                                MaterialTheme.colorScheme.primary.copy(
                                                    alpha = 0.15f + 0.85f * alpha
                                                )
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant
                                            },
                                            RoundedCornerShape(2.dp)
                                        )
                                )
                            }
                        }
                    }
                }
                Text(
                    "横向 0–23 时，纵向周一至周日",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SessionListCard(sessions: List<SessionRow>, viewModel: FocusStatsViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("停留会话", style = MaterialTheme.typography.titleMedium)
            if (sessions.isEmpty()) {
                EmptyText("还没有本地会话明细")
            } else {
                sessions.take(15).forEachIndexed { index, session ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                session.label,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                viewModel.formatDateTime(session.startAt) + " · " +
                                    viewModel.formatTimeRange(session.startAt, session.endAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            viewModel.formatDuration(session.durationMillis),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    if (index < sessions.take(15).lastIndex) {
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
