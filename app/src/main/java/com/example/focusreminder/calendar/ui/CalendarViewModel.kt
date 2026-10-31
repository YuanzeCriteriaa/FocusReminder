package com.example.focusreminder.calendar.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.calendar.data.CalendarEventInput
import com.example.focusreminder.calendar.data.CalendarRepository
import com.example.focusreminder.calendar.data.CalendarTaskInput
import com.example.focusreminder.core.database.CalendarCategoryEntity
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.CalendarTaskEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CalendarUiState(
    val month: YearMonth = YearMonth.now(),
    val selectedDate: LocalDate = LocalDate.now(),
    val events: List<CalendarEventEntity> = emptyList(),
    val tasks: List<CalendarTaskEntity> = emptyList(),
    val categories: List<CalendarCategoryEntity> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as FocusBookApplication).container.calendarRepository
    private val zone = ZoneId.systemDefault()

    private val _month = MutableStateFlow(YearMonth.now())
    private val _selectedDate = MutableStateFlow(LocalDate.now())
    private val _state = MutableStateFlow(CalendarUiState())
    val state: StateFlow<CalendarUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            _month.collect { month ->
                _state.update { it.copy(month = month) }
            }
        }
        viewModelScope.launch {
            _selectedDate.collect { date ->
                _state.update { it.copy(selectedDate = date) }
            }
        }
        viewModelScope.launch {
            _month.flatMapLatest { month ->
                val (start, end) = monthRange(month)
                combine(
                    repository.eventsBetween(start, end),
                    repository.tasksBetween(start, end)
                ) { events, tasks -> events to tasks }
            }.collect { (events, tasks) ->
                _state.update { it.copy(events = events, tasks = tasks) }
            }
        }
        viewModelScope.launch {
            repository.categories.collect { categories ->
                _state.update { it.copy(categories = categories) }
            }
        }
    }

    fun changeMonth(delta: Int) {
        val newMonth = _month.value.plusMonths(delta.toLong())
        _month.value = newMonth
        val today = LocalDate.now()
        _selectedDate.value = if (YearMonth.from(today) == newMonth) today else newMonth.atDay(1)
    }

    fun goToday() {
        _month.value = YearMonth.now()
        _selectedDate.value = LocalDate.now()
    }

    fun selectDate(date: LocalDate) {
        _selectedDate.value = date
        val month = YearMonth.from(date)
        if (month != _month.value) _month.value = month
    }

    fun saveEvent(input: CalendarEventInput) {
        viewModelScope.launch { repository.saveEvent(input) }
    }

    fun deleteEvent(id: Long) {
        viewModelScope.launch { repository.deleteEvent(id) }
    }

    fun saveTask(input: CalendarTaskInput) {
        viewModelScope.launch { repository.saveTask(input) }
    }

    fun deleteTask(id: Long) {
        viewModelScope.launch { repository.deleteTask(id) }
    }

    fun setTaskCompleted(id: Long, completed: Boolean) {
        viewModelScope.launch { repository.setTaskCompleted(id, completed) }
    }

    suspend fun reminderOffset(itemType: String, itemId: Long): Int? =
        repository.reminderOffset(itemType, itemId)

    fun dayEvents(date: LocalDate): List<CalendarEventEntity> {
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return _state.value.events
            .filter { it.startAt < end && it.endAt > start }
            .sortedBy { if (it.allDay) 0L else it.startAt }
    }

    fun dayTasks(date: LocalDate): List<CalendarTaskEntity> {
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return _state.value.tasks
            .filter { it.dueAt != null && it.dueAt >= start && it.dueAt < end }
            .sortedWith(compareBy({ it.completedAt != null }, { it.dueAt }))
    }

    fun eventDates(): Set<LocalDate> = _state.value.events
        .flatMap { event ->
            val first = Instant.ofEpochMilli(event.startAt).atZone(zone).toLocalDate()
            val last = Instant.ofEpochMilli(event.endAt - 1).atZone(zone).toLocalDate()
            generateSequence(first) { it.plusDays(1) }
                .takeWhile { !it.isAfter(last) }
                .toList()
        }
        .toSet()

    fun taskDates(): Set<LocalDate> = _state.value.tasks
        .mapNotNull { task ->
            task.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        }
        .toSet()

    fun categoryName(id: Long?): String =
        id?.let { categoryId ->
            _state.value.categories.firstOrNull { it.id == categoryId }?.name
        } ?: "未分类"

    fun categoryColor(id: Long?): String? =
        id?.let { categoryId ->
            _state.value.categories.firstOrNull { it.id == categoryId }?.color
        }

    fun timeRange(event: CalendarEventEntity): String {
        if (event.allDay) return "全天"
        val start = Instant.ofEpochMilli(event.startAt).atZone(zone)
        val end = Instant.ofEpochMilli(event.endAt).atZone(zone)
        val startDate = start.toLocalDate()
        val endDate = end.toLocalDate()
        return when {
            startDate == endDate -> "${start.format(TIME_FORMAT)}–${end.format(TIME_FORMAT)}"
            else -> "${startDate.format(SHORT_DATE)} ${start.format(TIME_FORMAT)} – " +
                "${endDate.format(SHORT_DATE)} ${end.format(TIME_FORMAT)}"
        }
    }

    fun taskTime(task: CalendarTaskEntity): String {
        val due = task.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone) } ?: return "无截止"
        return if (task.allDay) {
            due.toLocalDate().format(SHORT_DATE) + " 截止"
        } else {
            due.format(TIME_FORMAT) + " 截止"
        }
    }

    fun dateLabel(date: LocalDate): String =
        "${date.monthValue} 月 ${date.dayOfMonth} 日 ${weekdayName(date)}"

    fun reminderLabel(offset: Int?): String = CalendarRepository.reminderLabel(offset)

    fun parseDateTime(date: String, time: String): Long? = runCatching {
        LocalDate.parse(date.trim())
            .atTime(LocalTime.parse(time.trim()))
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    }.getOrNull()

    fun parseDate(date: String): LocalDate? =
        runCatching { LocalDate.parse(date.trim()) }.getOrNull()

    private fun monthRange(month: YearMonth): Pair<Long, Long> {
        val start = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return start to end
    }

    companion object {
        private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
        private val SHORT_DATE = DateTimeFormatter.ofPattern("M 月 d 日", Locale.getDefault())

        fun weekdayName(date: LocalDate): String = when (date.dayOfWeek.value) {
            1 -> "周一"
            2 -> "周二"
            3 -> "周三"
            4 -> "周四"
            5 -> "周五"
            6 -> "周六"
            else -> "周日"
        }

        fun weekdayShort(dayOfWeek: Int): String = when (dayOfWeek) {
            1 -> "一"
            2 -> "二"
            3 -> "三"
            4 -> "四"
            5 -> "五"
            6 -> "六"
            else -> "日"
        }
    }
}
