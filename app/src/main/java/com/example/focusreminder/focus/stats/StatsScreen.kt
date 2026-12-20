package com.example.focusreminder.focus.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.example.focusreminder.ai.AiAssistantNavigation
import com.example.focusreminder.ai.AiContextTab
import com.example.focusreminder.bookkeeping.ui.BookkeepingReportContent
import com.example.focusreminder.bookkeeping.ui.BookkeepingViewModel
import com.example.focusreminder.core.ui.CollapsibleCard
import com.example.focusreminder.core.ui.ChartBarPopup
import com.example.focusreminder.focus.data.AppTotal
import com.example.focusreminder.focus.data.DailyTotal
import com.example.focusreminder.focus.data.FocusStatsData
import com.example.focusreminder.focus.data.HeatCell
import com.example.focusreminder.focus.data.SessionDay
import com.example.focusreminder.focus.data.SessionRow
import com.example.focusreminder.focustimer.ui.FocusTimerStatsContent

@Composable
fun StatsScreen(
    viewModel: FocusStatsViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val bookkeepingViewModel: BookkeepingViewModel = viewModel()
    val bookkeepingState by bookkeepingViewModel.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var module by remember { mutableStateOf(0) }

    // v2.11.0 卡片折叠：默认全收起、摘要行可见；展开集合不持久化（与设置页分区折叠一致）
    var expandedSections by rememberSaveable { mutableStateOf(emptySet<String>()) }
    fun toggleSection(title: String) {
        expandedSections = if (title in expandedSections) expandedSections - title
        else expandedSections + title
    }

    // 摘要行（收起时显示）：在卡外读数据，收起时内容不参与组合
    val overviewSummary =
        "总时长 ${viewModel.formatDuration(state.data.totalMillis)} · 会话 ${state.data.sessionCount} 次"
    val trendPeak = state.data.dailyTotals.maxOfOrNull { it.millis } ?: 0L
    val trendAvg = if (state.dayCount > 0) state.data.totalMillis / state.dayCount else 0L
    val trendSummary = if (trendPeak <= 0L) {
        null
    } else {
        "日均 ${viewModel.formatDuration(trendAvg)} · 峰值 ${viewModel.formatDuration(trendPeak)}"
    }
    val rankingSummary = state.data.appTotals.firstOrNull()?.let {
        "最多：${it.label} ${viewModel.formatDuration(it.millis)}"
    }
    val heatPeak = state.data.heatmap.maxByOrNull { it.millis }?.takeIf { it.millis > 0L }
    val heatSummary = heatPeak?.let {
        "高峰：周${listOf("一", "二", "三", "四", "五", "六", "日")[it.dayOfWeek - 1]}" +
            " ${it.hour}–${it.hour + 1} 时"
    }
    val visibleSessionDays = state.data.sessionDays.filter { it.sessions.isNotEmpty() }
    val sessionRowCount = visibleSessionDays.sumOf { it.sessions.size }
    val sessionSummary = when {
        state.data.sessionDays.isEmpty() -> null
        sessionRowCount == 0 -> "还没有 ≥3 分钟的停留会话"
        else -> "${visibleSessionDays.size} 天 · $sessionRowCount 条"
    }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("统计", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "时间、金钱使用趋势",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { AiAssistantNavigation.openNewSession(AiContextTab.STATS) }) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = "生活参谋")
                }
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
                    label = { Text("监控") }
                )
                FilterChip(
                    selected = module == 2,
                    onClick = { module = 2 },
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
                BookkeepingReportContent(
                    state = bookkeepingState,
                    viewModel = bookkeepingViewModel
                )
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

        if (module == 2) {
            when {
                state.loading -> item { LoadingCard() }
                state.error != null -> item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(20.dp)) {
                            Text("加载失败", style = MaterialTheme.typography.titleSmall)
                            Text(
                                state.error ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
                else -> item {
                    FocusTimerStatsContent(
                        data = state.focusTimerStats,
                        expandedSections = expandedSections,
                        onToggleSection = ::toggleSection,
                        statsViewModel = viewModel
                    )
                }
            }
            return@LazyColumn
        }

        when {
            state.loading -> item { LoadingCard() }

            state.error != null -> item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp)) {
                        Text("加载失败", style = MaterialTheme.typography.titleSmall)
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
                    CollapsibleCard(
                        title = "总览",
                        expanded = "总览" in expandedSections,
                        onToggle = { toggleSection("总览") },
                        summary = overviewSummary
                    ) {
                        SummaryCard(
                            data = state.data,
                            yesterdayTotalMillis = state.yesterdayTotalMillis,
                            todayTotalMillis = state.todayTotalMillis,
                            dayCount = state.dayCount,
                            viewModel = viewModel
                        )
                    }
                }
                item {
                    CollapsibleCard(
                        title = "每日时长",
                        expanded = "每日时长" in expandedSections,
                        onToggle = { toggleSection("每日时长") },
                        summary = trendSummary
                    ) {
                        DailyTrendCard(state.data, viewModel)
                    }
                }
                item {
                    CollapsibleCard(
                        title = "应用排行",
                        expanded = "应用排行" in expandedSections,
                        onToggle = { toggleSection("应用排行") },
                        summary = rankingSummary
                    ) {
                        AppRankingCard(state.data.appTotals, viewModel)
                    }
                }
                item {
                    CollapsibleCard(
                        title = "时段分布",
                        expanded = "时段分布" in expandedSections,
                        onToggle = { toggleSection("时段分布") },
                        summary = heatSummary
                    ) {
                        HeatmapCard(state.data.heatmap, viewModel)
                    }
                }
                item {
                    CollapsibleCard(
                        title = "停留会话",
                        expanded = "停留会话" in expandedSections,
                        onToggle = { toggleSection("停留会话") },
                        summary = sessionSummary
                    ) {
                        SessionListCard(state.data.sessionDays, viewModel)
                    }
                }
                if (state.data.hasSystemData) {
                    item {
                        Text(
                            "部分日期由系统使用记录回填，仅计入日汇总。",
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
    yesterdayTotalMillis: Long,
    todayTotalMillis: Long,
    dayCount: Int,
    viewModel: FocusStatsViewModel
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatItem("总时长", viewModel.formatDuration(data.totalMillis))
                StatItem("会话", "${data.sessionCount} 次")
                StatItem("应用", "${data.appTotals.size} 个")
            }
            val average = if (dayCount > 0) data.totalMillis / dayCount else 0L
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "日均 ${viewModel.formatDuration(average)}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "昨日 ${viewModel.formatDuration(yesterdayTotalMillis)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // 今日 vs 昨日（单日对比），范围日均不带对比。
            val delta = if (yesterdayTotalMillis > 0L && todayTotalMillis > 0L) {
                (todayTotalMillis - yesterdayTotalMillis).toFloat() /
                    yesterdayTotalMillis.toFloat() * 100f
            } else {
                null
            }
            val deltaText = when {
                delta != null -> {
                    val prefix = if (delta >= 0f) "+" else ""
                    "今日较昨日 ${prefix}${String.format(java.util.Locale.getDefault(), "%.0f", delta)}%"
                }
                todayTotalMillis > 0L -> "昨日无记录"
                yesterdayTotalMillis > 0L -> "今日暂无记录"
                else -> ""
            }
            if (deltaText.isNotEmpty()) {
                Text(
                    deltaText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (delta != null && delta > 0f) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            if (data.anomaly) {
                Text(
                    "统计异常：总时长超过该范围的天数 × 24 小时，请刷新；若持续出现请反馈。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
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
private fun DailyTrendCard(
    data: FocusStatsData,
    viewModel: FocusStatsViewModel
) {
    var selectedDay by remember(data.dailyTotals) { mutableStateOf<DailyTotal?>(null) }
    val maxMillis = data.dailyTotals.maxOfOrNull { it.millis } ?: 0L
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (maxMillis <= 0L) {
                EmptyText("这个范围内还没有使用记录")
            } else {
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
                            data.dailyTotals.forEach { day ->
                                val fraction = day.millis.toFloat() / maxMillis.toFloat()
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(fraction.coerceIn(0.02f, 1f))
                                        .clickable(enabled = day.millis > 0L) {
                                            selectedDay = day
                                        }
                                        .background(
                                            if (day.fromSystem) {
                                                MaterialTheme.colorScheme.tertiary
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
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
                                            detail = viewModel.formatDuration(day.millis) +
                                                " · " + if (day.fromSystem) "系统回填" else "本地精确",
                                            onDismiss = { selectedDay = null }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (data.dailyTotals.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val first = data.dailyTotals.first()
                        val last = data.dailyTotals.last()
                        Text(
                            viewModel.formatDay(first.date),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (data.dailyTotals.size > 10) {
                            Text(
                                viewModel.formatDay(data.dailyTotals[data.dailyTotals.size / 2].date),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            viewModel.formatDay(last.date),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (data.dailyTotals.any { it.fromSystem }) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            Modifier
                                .size(10.dp)
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                        )
                        Text("本地精确", style = MaterialTheme.typography.labelSmall)
                        Box(
                            Modifier
                                .size(10.dp)
                                .background(MaterialTheme.colorScheme.tertiary, RoundedCornerShape(2.dp))
                        )
                        Text("系统回填", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
}

@Composable
private fun AppRankingCard(appTotals: List<AppTotal>, viewModel: FocusStatsViewModel) {
    val maxMillis = appTotals.maxOfOrNull { it.millis } ?: 0L
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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

@Composable
private fun HeatmapCard(
    heatmap: List<HeatCell>,
    viewModel: FocusStatsViewModel
) {
    var selectedCell by remember(heatmap) { mutableStateOf<HeatCell?>(null) }
    val maxMillis = heatmap.maxOfOrNull { it.millis } ?: 0L
    val values = heatmap.associateBy { it.dayOfWeek to it.hour }
    val dayNames = listOf("一", "二", "三", "四", "五", "六", "日")
    val peak = heatmap.maxByOrNull { it.millis }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                val isPeak = peak != null && peak.dayOfWeek == day &&
                                    peak.hour == hour && peak.millis > 0L
                                val isSelected = selectedCell?.dayOfWeek == day &&
                                    selectedCell?.hour == hour
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(16.dp)
                                        .padding(1.dp)
                                        .clickable(enabled = millis > 0L) {
                                            selectedCell = HeatCell(day, hour, millis)
                                        }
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
                                        .then(
                                            when {
                                                isSelected -> Modifier.border(
                                                    2.dp,
                                                    MaterialTheme.colorScheme.onSurface,
                                                    RoundedCornerShape(2.dp)
                                                )

                                                isPeak -> Modifier.border(
                                                    1.dp,
                                                    MaterialTheme.colorScheme.onSurface,
                                                    RoundedCornerShape(2.dp)
                                                )

                                                else -> Modifier
                                            }
                                        )
                                )
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(20.dp))
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        listOf("0时", "6时", "12时", "18时", "23时").forEach {
                            Text(
                                it,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("低", style = MaterialTheme.typography.labelSmall)
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(12.dp)
                            .background(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                RoundedCornerShape(2.dp)
                            )
                    )
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(12.dp)
                            .background(
                                MaterialTheme.colorScheme.primary,
                                RoundedCornerShape(2.dp)
                            )
                    )
                    Text("高", style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "仅本地精确会话",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (peak != null && peak.millis > 0L) {
                    Text(
                        "高峰：周${dayNames[peak.dayOfWeek - 1]} ${peak.hour}–${peak.hour + 1} 时 · " +
                            viewModel.formatDuration(peak.millis),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                selectedCell?.let { cell ->
                    Text(
                        "已选：周${dayNames[cell.dayOfWeek - 1]} ${cell.hour}–${cell.hour + 1} 时 · " +
                            "累计 ${viewModel.formatDuration(cell.millis)}（范围内所有该时段）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
}

@Composable
private fun SessionListCard(sessionDays: List<SessionDay>, viewModel: FocusStatsViewModel) {
    val visibleDays = sessionDays.filter { it.sessions.isNotEmpty() }
    val shortOnlyDays = sessionDays.filter { it.sessions.isEmpty() }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val sessionRows = visibleDays.sumOf { it.sessions.size }
    val shortSessions = sessionDays.sumOf { it.shortCount }
    val summary = when {
        sessionDays.isEmpty() -> "还没有本地会话明细"
        sessionRows == 0 -> "还没有 ≥3 分钟的停留会话"
        else -> buildString {
            append("${visibleDays.size} 天 · ${sessionRows} 条")
            if (shortSessions > 0) {
                append("，另有 ${shortSessions} 段短会话")
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.weight(1f))
                if (sessionDays.isNotEmpty()) {
                    TextButton(onClick = { expanded = !expanded }) {
                        Text(if (expanded) "收起" else "展开")
                    }
                }
            }
            if (!expanded) {
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (sessionDays.isEmpty()) {
                EmptyText("还没有本地会话明细")
            } else {
                if (visibleDays.isEmpty()) {
                    Text(
                        "还没有 ≥3 分钟的停留会话",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                visibleDays.forEachIndexed { dayIndex, day ->
                    Text(
                        viewModel.formatDate(day.date),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = if (dayIndex == 0) 0.dp else 8.dp)
                    )
                    day.sessions.forEach { session ->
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
                                    viewModel.formatTimeRange(session.startAt, session.endAt) +
                                        if (session.mergedCount > 1) {
                                            " · 合并 ${session.mergedCount} 段"
                                        } else {
                                            ""
                                        },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                viewModel.formatDuration(session.durationMillis),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                    if (day.shortCount > 0) {
                        Text(
                            "另有 ${day.shortCount} 段短会话，共 " +
                                viewModel.formatDuration(day.shortMillis),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (dayIndex < visibleDays.lastIndex || shortOnlyDays.isNotEmpty()) {
                        HorizontalDivider(Modifier.padding(top = 6.dp))
                    }
                }
                if (shortOnlyDays.isNotEmpty()) {
                    Text(
                        "另有 ${shortOnlyDays.size} 天只有短会话，共 " +
                            "${shortOnlyDays.sumOf { it.shortCount }} 段，" +
                            viewModel.formatDuration(shortOnlyDays.sumOf { it.shortMillis }),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
