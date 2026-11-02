package com.example.focusreminder.focus.data

import android.app.usage.UsageStatsManager
import android.content.Context
import android.util.Log
import com.example.focusreminder.Rule
import com.example.focusreminder.core.database.FocusDailyUsageEntity
import com.example.focusreminder.core.database.FocusMonthlyAggEntity
import com.example.focusreminder.core.database.FocusSegmentEntity
import com.example.focusreminder.core.database.FocusStatsDao
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class DailyTotal(
    val date: LocalDate,
    val millis: Long,
    val fromSystem: Boolean
)

data class AppTotal(
    val packageName: String,
    val label: String,
    val millis: Long
)

data class HeatCell(
    val dayOfWeek: Int,
    val hour: Int,
    val millis: Long
)

data class SessionRow(
    val packageName: String,
    val label: String,
    val startAt: Long,
    val endAt: Long,
    val durationMillis: Long,
    val mergedCount: Int = 1
)

data class SessionDay(
    val date: LocalDate,
    val sessions: List<SessionRow>,
    val shortCount: Int,
    val shortMillis: Long
)

data class FocusStatsData(
    val dailyTotals: List<DailyTotal> = emptyList(),
    val appTotals: List<AppTotal> = emptyList(),
    val heatmap: List<HeatCell> = emptyList(),
    val sessions: List<SessionRow> = emptyList(),
    val sessionDays: List<SessionDay> = emptyList(),
    val totalMillis: Long = 0L,
    val sessionCount: Int = 0,
    val hasSystemData: Boolean = false,
    val anomaly: Boolean = false
)

/**
 * 专注统计仓库：
 * - 本地精确段（LOCAL）优先；
 * - 某天某应用没有本地段时，使用 UsageStats 回填（SYSTEM）；
 * - 明细保留 1 年，更早数据按月聚合后删除明细。
 */
class FocusStatsRepository(
    private val context: Context,
    private val dao: FocusStatsDao
) {
    suspend fun recordSegment(
        ruleId: Long?,
        packageName: String,
        startAt: Long,
        endAt: Long
    ) {
        val duration = endAt - startAt
        if (duration < MIN_SEGMENT_MS) return
        dao.insertSegment(
            FocusSegmentEntity(
                ruleId = ruleId,
                packageName = packageName,
                startAt = startAt,
                endAt = endAt,
                durationMillis = duration,
                source = SOURCE_LOCAL,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun backfillRecent(rules: List<Rule>, days: Int = 30) {
        val packages = rules.map { it.packageName }.toSet()
        if (packages.isEmpty()) return

        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val end = System.currentTimeMillis()
        val begin = end - days * 24L * 60L * 60L * 1000L
        val stats = try {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, begin, end)
        } catch (_: Exception) {
            return
        }
        if (stats.isNullOrEmpty()) return

        val zone = ZoneId.systemDefault()
        val perDatePackage = mutableMapOf<Pair<String, String>, Long>()
        for (usage in stats) {
            if (usage.packageName !in packages) continue
            if (usage.lastTimeStamp <= 0L || usage.totalTimeInForeground <= 0L) continue
            val date = Instant.ofEpochMilli(usage.lastTimeStamp)
                .atZone(zone)
                .toLocalDate()
                .toString()
            val key = date to usage.packageName
            perDatePackage[key] = maxOf(perDatePackage[key] ?: 0L, usage.totalTimeInForeground)
        }
        if (perDatePackage.isEmpty()) return

        Log.d("FocusStats", "backfill stats=${stats.size} matched=${perDatePackage.size}")
        val now = System.currentTimeMillis()
        dao.upsertDaily(
            perDatePackage.map { (key, millis) ->
                FocusDailyUsageEntity(
                    date = key.first,
                    packageName = key.second,
                    totalMillis = millis,
                    source = SOURCE_SYSTEM,
                    updatedAt = now
                )
            }
        )
    }

    suspend fun loadStats(
        startDate: LocalDate,
        endDate: LocalDate,
        rules: List<Rule>
    ): FocusStatsData {
        val zone = ZoneId.systemDefault()
        val startAt = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val endAt = endDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val segments = dao.segmentsBetween(startAt, endAt)
        val daily = dao.dailyBetween(startDate.toString(), endDate.toString())
        Log.d("FocusStats", "load segments=${segments.size} daily=${daily.size}")
        val labels = rules.associate { it.packageName to it.appLabel }

        // 旧版本短离开续算会把历史累计重复写进分段；先按应用合并重叠区间，
        // 历史数据和未来数据都按“实际占用时间”统计。
        val intervals = normalizeIntervals(segments, startAt, endAt)
        val localByDatePackage = mutableMapOf<Pair<String, String>, Long>()
        intervals.forEach { interval ->
            var cursor = Instant.ofEpochMilli(interval.startAt).atZone(zone)
            val end = Instant.ofEpochMilli(interval.endAt).atZone(zone)
            while (cursor.isBefore(end)) {
                val nextMidnight = cursor.toLocalDate()
                    .plusDays(1)
                    .atStartOfDay(zone)
                val sliceEnd = if (nextMidnight.isBefore(end)) nextMidnight else end
                val millis = Duration.between(cursor, sliceEnd).toMillis()
                if (millis > 0L) {
                    val key = cursor.toLocalDate().toString() to interval.packageName
                    localByDatePackage[key] = (localByDatePackage[key] ?: 0L) + millis
                }
                cursor = sliceEnd
            }
        }

        val systemByDatePackage = daily
            .filter { it.source == SOURCE_SYSTEM }
            .associate { (it.date to it.packageName) to it.totalMillis }

        val effective = mutableMapOf<Pair<String, String>, Long>()
        effective.putAll(systemByDatePackage)
        effective.putAll(localByDatePackage) // 本地优先

        val dates = generateSequence(startDate) { it.plusDays(1) }
            .takeWhile { !it.isAfter(endDate) }
            .toList()

        val dailyTotals = dates.map { date ->
            val dateKey = date.toString()
            var millis = 0L
            var fromSystem = false
            for ((key, value) in effective) {
                if (key.first != dateKey) continue
                millis += value
                if (key !in localByDatePackage) fromSystem = true
            }
            DailyTotal(date, millis, fromSystem)
        }

        val appTotals = effective
            .entries
            .groupBy { it.key.second }
            .map { (packageName, entries) ->
                AppTotal(
                    packageName = packageName,
                    label = labels[packageName] ?: packageName,
                    millis = entries.sumOf { it.value }
                )
            }
            .filter { it.millis > 0L }
            .sortedByDescending { it.millis }

        val heatmap = buildHeatmap(intervals, zone)
        val mergedSessions = mergeSessions(intervals, labels)
        val sessionDays = mergedSessions
            .groupBy { session ->
                Instant.ofEpochMilli(session.startAt).atZone(zone).toLocalDate()
            }
            .map { (date, sessions) ->
                val visible = sessions
                    .filter { it.durationMillis >= SESSION_MIN_DISPLAY_MS }
                    .sortedByDescending { it.startAt }
                val short = sessions.filter { it.durationMillis < SESSION_MIN_DISPLAY_MS }
                SessionDay(
                    date = date,
                    sessions = visible,
                    shortCount = short.size,
                    shortMillis = short.sumOf { it.durationMillis }
                )
            }
            .sortedByDescending { it.date }

        val totalMillis = effective.values.sum()
        val physicalLimit = dates.size * 24L * 60L * 60L * 1000L
        return FocusStatsData(
            dailyTotals = dailyTotals,
            appTotals = appTotals,
            heatmap = heatmap,
            sessions = mergedSessions,
            sessionDays = sessionDays,
            totalMillis = totalMillis,
            sessionCount = mergedSessions.size,
            hasSystemData = effective.keys.any { it !in localByDatePackage },
            anomaly = totalMillis > physicalLimit
        )
    }

    private data class LocalInterval(
        val packageName: String,
        val startAt: Long,
        val endAt: Long
    )

    private fun normalizeIntervals(
        segments: List<FocusSegmentEntity>,
        rangeStart: Long,
        rangeEnd: Long
    ): List<LocalInterval> {
        val result = mutableListOf<LocalInterval>()
        segments.groupBy { it.packageName }.forEach { (packageName, list) ->
            val sorted = list
                .mapNotNull { segment ->
                    val start = maxOf(segment.startAt, rangeStart)
                    val end = minOf(segment.endAt, rangeEnd)
                    if (end > start) LocalInterval(packageName, start, end) else null
                }
                .sortedBy { it.startAt }
            var current: LocalInterval? = null
            sorted.forEach { interval ->
                val existing = current
                if (existing == null) {
                    current = interval
                } else if (interval.startAt <= existing.endAt) {
                    current = existing.copy(endAt = maxOf(existing.endAt, interval.endAt))
                } else {
                    result += existing
                    current = interval
                }
            }
            current?.let { result += it }
        }
        return result
    }

    private fun mergeSessions(
        intervals: List<LocalInterval>,
        labels: Map<String, String>
    ): List<SessionRow> {
        val merged = mutableListOf<SessionRow>()
        intervals.groupBy { it.packageName }.forEach { (packageName, list) ->
            val sorted = list.sortedBy { it.startAt }
            var startAt = 0L
            var endAt = 0L
            var duration = 0L
            var count = 0

            fun flush() {
                if (count == 0) return
                merged += SessionRow(
                    packageName = packageName,
                    label = labels[packageName] ?: packageName,
                    startAt = startAt,
                    endAt = endAt,
                    durationMillis = duration,
                    mergedCount = count
                )
            }

            sorted.forEach { interval ->
                if (count == 0) {
                    startAt = interval.startAt
                    endAt = interval.endAt
                    duration = interval.endAt - interval.startAt
                    count = 1
                } else if (interval.startAt - endAt <= SESSION_MERGE_GAP_MS) {
                    endAt = maxOf(endAt, interval.endAt)
                    duration += interval.endAt - interval.startAt
                    count += 1
                } else {
                    flush()
                    startAt = interval.startAt
                    endAt = interval.endAt
                    duration = interval.endAt - interval.startAt
                    count = 1
                }
            }
            flush()
        }
        return merged.sortedByDescending { it.startAt }
    }

    /** 1 年明细保留 + 更早按月聚合。 */
    suspend fun maintain() {
        val now = System.currentTimeMillis()
        val cutoff = now - RETAIN_DAYS * 24L * 60L * 60L * 1000L
        val oldSegments = dao.segmentsBefore(cutoff)
        if (oldSegments.isNotEmpty()) {
            val zone = ZoneId.systemDefault()
            val aggregated = oldSegments
                .groupBy { segment ->
                    val month = YearMonth.from(
                        Instant.ofEpochMilli(segment.startAt).atZone(zone)
                    ).toString()
                    month to segment.packageName
                }
                .map { (key, list) ->
                    FocusMonthlyAggEntity(
                        yearMonth = key.first,
                        packageName = key.second,
                        totalMillis = list.sumOf { it.durationMillis },
                        sessionCount = list.size,
                        source = SOURCE_LOCAL
                    )
                }
            if (aggregated.isNotEmpty()) dao.upsertMonthly(aggregated)
            dao.deleteSegmentsBefore(cutoff)
        }

        val cutoffDate = Instant.ofEpochMilli(cutoff)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .toString()
        dao.deleteDailyBefore(cutoffDate)
    }

    private fun buildHeatmap(
        intervals: List<LocalInterval>,
        zone: ZoneId
    ): List<HeatCell> {
        val values = mutableMapOf<Pair<Int, Int>, Long>()
        for (interval in intervals) {
            var cursor = Instant.ofEpochMilli(interval.startAt).atZone(zone)
            val end = Instant.ofEpochMilli(interval.endAt).atZone(zone)
            while (cursor.isBefore(end)) {
                val nextHour = cursor.truncatedTo(ChronoUnit.HOURS).plusHours(1)
                val sliceEnd = if (nextHour.isBefore(end)) nextHour else end
                val millis = Duration.between(cursor, sliceEnd).toMillis()
                if (millis > 0L) {
                    val key = cursor.dayOfWeek.value to cursor.hour
                    values[key] = (values[key] ?: 0L) + millis
                }
                cursor = sliceEnd
            }
        }
        return values.map { (key, millis) ->
            HeatCell(dayOfWeek = key.first, hour = key.second, millis = millis)
        }
    }

    companion object {
        const val SOURCE_LOCAL = "LOCAL"
        const val SOURCE_SYSTEM = "SYSTEM"
        private const val MIN_SEGMENT_MS = 1_000L
        private const val SESSION_MERGE_GAP_MS = 5 * 60 * 1000L
        private const val SESSION_MIN_DISPLAY_MS = 3 * 60 * 1000L
        private const val RETAIN_DAYS = 365L
    }
}
