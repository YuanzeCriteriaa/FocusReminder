package com.example.focusreminder.focus.stats

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.focus.data.FocusStatsData
import com.example.focusreminder.focustimer.data.FocusTimerLogic
import com.example.focusreminder.focustimer.data.FocusTimerStatsData
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class StatsRange(val label: String) {
    WEEK("7 天"),
    MONTH30("30 天"),
    THIS_MONTH("本月");

    fun startDate(today: LocalDate): LocalDate = when (this) {
        WEEK -> today.minusDays(6)
        MONTH30 -> today.minusDays(29)
        THIS_MONTH -> today.withDayOfMonth(1)
    }

    fun previousStartDate(today: LocalDate): LocalDate = when (this) {
        WEEK -> today.minusDays(13)
        MONTH30 -> today.minusDays(59)
        THIS_MONTH -> today.withDayOfMonth(1).minusMonths(1)
    }

    fun previousEndDate(today: LocalDate): LocalDate = when (this) {
        WEEK -> today.minusDays(7)
        MONTH30 -> today.minusDays(30)
        THIS_MONTH -> today.withDayOfMonth(1).minusDays(1)
    }
}

data class FocusStatsUiState(
    val loading: Boolean = true,
    val range: StatsRange = StatsRange.WEEK,
    val data: FocusStatsData = FocusStatsData(),
    val focusTimerStats: FocusTimerStatsData = FocusTimerStatsData(),
    val yesterdayTotalMillis: Long = 0L,
    val todayTotalMillis: Long = 0L,
    val dayCount: Int = 0,
    val error: String? = null
)

class FocusStatsViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as FocusBookApplication).container
    private val statsRepository = container.focusStatsRepository
    private val ruleRepository = container.focusRuleRepository
    private val focusTimerRepository = container.focusTimerRepository

    private val _state = MutableStateFlow(FocusStatsUiState())
    val state: StateFlow<FocusStatsUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun setRange(range: StatsRange) {
        if (_state.value.range == range) return
        _state.update { it.copy(range = range) }
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                var rules = ruleRepository.currentRules()
                if (rules.isEmpty()) {
                    ruleRepository.refresh()
                    rules = ruleRepository.currentRules()
                }
                statsRepository.backfillRecent(rules)
                statsRepository.maintain()

                val today = LocalDate.now()
                val range = _state.value.range
                val start = range.startDate(today)
                val data = statsRepository.loadStats(start, today, rules)
                val yesterday = today.minusDays(1)
                val yesterdayData = statsRepository.loadStats(yesterday, yesterday, rules)
                // 查询起点放宽到 minOf(start, yesterday)，避免「本月」恰逢 1 号时漏掉昨日对比数据；
                // 连胜天数计算向前回溯最多 365 天（轻量全量范围查询）。
                val zone = ZoneId.systemDefault()
                val queryStartDate = minOf(start, yesterday, today.minusDays(365))
                val queryStartMillis = queryStartDate.atStartOfDay(zone).toInstant().toEpochMilli()
                val queryEndMillis = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val timerSessions = runCatching {
                    focusTimerRepository.loadSessionsBetween(queryStartMillis, queryEndMillis)
                }.getOrDefault(emptyList())
                val focusTimerStats = FocusTimerLogic.aggregateStats(
                    sessions = timerSessions,
                    startDate = start,
                    endDate = today,
                    today = today,
                    zone = zone
                )
                val dayCount = (java.time.temporal.ChronoUnit.DAYS.between(start, today) + 1)
                    .toInt()
                    .coerceAtLeast(1)
                _state.update {
                    it.copy(
                        loading = false,
                        data = data,
                        focusTimerStats = focusTimerStats,
                        yesterdayTotalMillis = yesterdayData.totalMillis,
                        todayTotalMillis = data.dailyTotals
                            .firstOrNull { day -> day.date == today }?.millis ?: 0L,
                        dayCount = dayCount
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        error = e.message ?: "加载失败"
                    )
                }
            }
        }
    }

    fun formatDuration(ms: Long): String {
        val totalMinutes = ms / 60_000L
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours > 0 -> "${hours} 小时 ${minutes} 分"
            minutes > 0 -> "${minutes} 分"
            else -> "${ms / 1000} 秒"
        }
    }

    fun formatAxisDuration(ms: Long): String {
        val totalMinutes = ms / 60_000L
        return if (totalMinutes >= 60) {
            String.format(Locale.getDefault(), "%.1f h", totalMinutes / 60.0)
        } else {
            "$totalMinutes m"
        }
    }

    fun formatDay(date: LocalDate): String =
        date.format(DateTimeFormatter.ofPattern("M/d", Locale.getDefault()))

    fun formatDate(date: LocalDate): String =
        date.format(DateTimeFormatter.ofPattern("M 月 d 日 E", Locale.getDefault()))

    fun formatDateTime(epochMillis: Long): String {
        val dateTime = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
        return dateTime.format(DateTimeFormatter.ofPattern("M/d HH:mm", Locale.getDefault()))
    }

    fun formatTimeRange(startAt: Long, endAt: Long): String {
        val start = Instant.ofEpochMilli(startAt).atZone(ZoneId.systemDefault())
        val end = Instant.ofEpochMilli(endAt).atZone(ZoneId.systemDefault())
        return start.format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())) +
            "–" + end.format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()))
    }
}
