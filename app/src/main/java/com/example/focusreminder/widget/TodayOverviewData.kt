package com.example.focusreminder.widget

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.TodoEntity
import com.example.focusreminder.calendar.data.IcsEngine
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.first

/** 卡片下半区模式：日程 / 待办，选择持久化到 DataStore。 */
const val WIDGET_MODE_SCHEDULE = "schedule"
const val WIDGET_MODE_TODO = "todo"

private val Context.widgetStore by preferencesDataStore(name = "widget_overview")

object WidgetModePrefs {
    private val KEY_MODE = stringPreferencesKey("mode")

    suspend fun get(context: Context): String =
        context.applicationContext.widgetStore.data.first()[KEY_MODE]
            ?: WIDGET_MODE_SCHEDULE

    suspend fun set(context: Context, mode: String) {
        context.applicationContext.widgetStore.edit { it[KEY_MODE] = mode }
    }
}

/** 日程条目（自建日程 + ICS 忙事件合并后的统一形态）。 */
data class WidgetScheduleItem(
    val title: String,
    val location: String?,
    val startAt: Long,
    val endAt: Long,
    val ongoing: Boolean
) : java.io.Serializable

/** 待办条目。 */
data class WidgetTodoItem(
    val title: String,
    val timeLabel: String?
) : java.io.Serializable

/** 今日总览卡的一次快照。 */
data class TodayOverviewData(
    val dateLabel: String,
    val expenseCents: Long,
    val incomeCents: Long,
    val balanceCents: Long,
    val mode: String,
    val schedule: List<WidgetScheduleItem>,
    val remainingCount: Int,
    val doneCount: Int,
    val totalCount: Int,
    val todos: List<WidgetTodoItem>
) : java.io.Serializable {
        companion object {
            private const val TAG = "WidgetOverview"

            suspend fun load(context: Context): TodayOverviewData {
                val app = context.applicationContext as FocusBookApplication
                val container = app.container
                val zone = ZoneId.systemDefault()
                val today = LocalDate.now()
                val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
                val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val now = System.currentTimeMillis()

                // 上半区：本月收支（与记账页头部「支出/收入/结余」同口径）
                val monthStart = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val monthEnd = today.plusMonths(1).withDayOfMonth(1)
                    .atStartOfDay(zone).toInstant().toEpochMilli()
                val transactions = container.bookkeepingRepository.loadTransactions(monthStart, monthEnd)
                val expense = transactions.filter { it.type == "EXPENSE" }.sumOf { it.amountCents }
                val income = transactions.filter { it.type == "INCOME" }.sumOf { it.amountCents }

                // 下半区·日程：自建日程（启用、非全天）+ ICS 忙事件（非 transparent、非全天）
                val selfEvents = container.calendarRepository
                    .eventsBetween(dayStart, dayEnd).first()
                    .filter { it.enabled && !it.allDay && it.endAt > dayStart && it.startAt < dayEnd }
                val icsEvents = container.icsRepository.occurrencesBetween(dayStart, dayEnd)
                    .filter { !it.transparent && !it.allDay && it.endAt > dayStart && it.startAt < dayEnd }
                val schedule = (
                    selfEvents.map { it.toWidgetItem(now) } +
                        icsEvents.map { it.toWidgetItem(now) }
                    ).sortedBy { it.startAt }
                val remaining = schedule.count { it.startAt > now }

                // 下半区·待办：今日完成 /（今日完成 + 全部未完成）
                val allTodos = container.todoRepository.loadAll()
                val doneCount = allTodos.count {
                    it.completedAt != null && it.completedAt >= dayStart && it.completedAt < dayEnd
                }
                val active = allTodos
                    .filter { it.completedAt == null && it.enabled }
                    .sortedBy { it.startAt }

                android.util.Log.d(
                    TAG,
                    "load tx=${transactions.size} selfEvents=${selfEvents.size} " +
                        "ics=${icsEvents.size} todos=${active.size} day=[$dayStart,$dayEnd)"
                )

                return TodayOverviewData(
                dateLabel = "${today.monthValue}月${today.dayOfMonth}日 ${weekdayName(today)}",
                expenseCents = expense,
                incomeCents = income,
                balanceCents = income - expense,
                mode = WidgetModePrefs.get(context),
                schedule = schedule,
                remainingCount = remaining,
                doneCount = doneCount,
                totalCount = doneCount + active.size,
                todos = active.take(2).map { it.toWidgetItem(zone) }
            )
        }

        private fun CalendarEventEntity.toWidgetItem(now: Long) = WidgetScheduleItem(
            title = title,
            location = location,
            startAt = startAt,
            endAt = endAt,
            ongoing = now >= startAt && now < endAt
        )

        private fun IcsEngine.IcsOccurrence.toWidgetItem(now: Long) = WidgetScheduleItem(
            title = title,
            location = location,
            startAt = startAt,
            endAt = endAt,
            ongoing = now >= startAt && now < endAt
        )

        private fun TodoEntity.toWidgetItem(zone: ZoneId): WidgetTodoItem {
            val time = Instant.ofEpochMilli(startAt).atZone(zone).toLocalDateTime()
            val label = if (time.toLocalDate() == LocalDate.now(zone)) {
                time.format(DateTimeFormatter.ofPattern("HH:mm"))
            } else {
                time.format(DateTimeFormatter.ofPattern("M/d HH:mm"))
            }
            return WidgetTodoItem(title = title, timeLabel = label)
        }

        private fun weekdayName(date: LocalDate): String = when (date.dayOfWeek.value) {
            1 -> "周一"
            2 -> "周二"
            3 -> "周三"
            4 -> "周四"
            5 -> "周五"
            6 -> "周六"
            else -> "周日"
        }
    }
}

/** 紧凑金额格式：千元内两位小数，千元以上取整，万元以上一位小数加「万」。 */
fun widgetMoney(cents: Long): String {
    val value = Math.abs(cents) / 100.0
    val body = when {
        value >= 10000f -> String.format(Locale.CHINA, "%.1f万", value / 10000)
        value >= 1000f -> String.format(Locale.CHINA, "%.0f", value)
        else -> String.format(Locale.CHINA, "%.2f", value)
    }
    return (if (cents < 0) "-¥" else "¥") + body
}
