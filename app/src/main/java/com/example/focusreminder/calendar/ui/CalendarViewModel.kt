package com.example.focusreminder.calendar.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.calendar.data.CalendarEventInput
import com.example.focusreminder.calendar.data.CalendarRepository
import com.example.focusreminder.calendar.data.CalendarSearchEngine
import com.example.focusreminder.calendar.data.CalendarSearchFilters
import com.example.focusreminder.calendar.data.CalendarSearchResult
import com.example.focusreminder.calendar.data.CalendarTaskInput
import com.example.focusreminder.calendar.data.ReminderInput
import com.example.focusreminder.calendar.data.ReminderOverviewItem
import com.example.focusreminder.calendar.data.ReminderRules
import com.example.focusreminder.calendar.data.ReminderScheduleCalculator
import com.example.focusreminder.calendar.data.ReminderSlot
import com.example.focusreminder.calendar.data.IcsEngine
import com.example.focusreminder.calendar.data.IcsRepository
import com.example.focusreminder.core.database.AssignmentEntity
import com.example.focusreminder.core.database.CalendarCategoryEntity
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.CalendarTaskEntity
import com.example.focusreminder.core.database.IcsEventEntity
import com.example.focusreminder.core.database.ReminderItemEntity
import com.example.focusreminder.core.database.ReminderOccurrenceEntity
import com.example.focusreminder.core.database.TodoEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CalendarUiState(
    val month: YearMonth = YearMonth.now(),
    val selectedDate: LocalDate = LocalDate.now(),
    val events: List<CalendarEventEntity> = emptyList(),
    val tasks: List<CalendarTaskEntity> = emptyList(),
    val categories: List<CalendarCategoryEntity> = emptyList(),
    val reminders: List<ReminderItemEntity> = emptyList(),
    val reminderOccurrences: List<ReminderOccurrenceEntity> = emptyList(),
    val pendingReminderOccurrences: List<ReminderOccurrenceEntity> = emptyList()
)

data class DayReminderItem(
    val reminder: ReminderItemEntity,
    val times: List<Int>,
    val status: String,
    val allDay: Boolean,
    val nextAlertAt: Long?
)

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as FocusBookApplication).container.calendarRepository
    private val reminderRepository = (application as FocusBookApplication).container.reminderRepository
    private val todoRepository = (application as FocusBookApplication).container.todoRepository
    private val icsRepository = (application as FocusBookApplication).container.icsRepository
    private val assignmentRepository = (application as FocusBookApplication).container.assignmentRepository
    private val zone = ZoneId.systemDefault()

    /** 活跃待办（未完成、未停用），日视图"待办"区块直接展示。 */
    val activeTodos: StateFlow<List<TodoEntity>> = todoRepository.observeActive()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 已停用待办：单独展示，可重新启用。 */
    val disabledTodos: StateFlow<List<TodoEntity>> = todoRepository.observeDisabled()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 已完成待办：在待办总览中展示，可撤销或手动清空。 */
    val completedTodos: StateFlow<List<TodoEntity>> = todoRepository.observeCompleted()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ── 独立作业模块（v2.9.9）──────────────────────────────────────────

    /** 全部作业（未完成在前按截止升序，已完成在后），日视图"作业"区块直接展示。 */
    val assignments: StateFlow<List<AssignmentEntity>> = assignmentRepository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun saveAssignment(assignment: AssignmentEntity) {
        viewModelScope.launch { assignmentRepository.save(assignment) }
    }

    fun completeAssignment(id: Long) {
        viewModelScope.launch { assignmentRepository.complete(id) }
    }

    fun undoCompleteAssignment(id: Long) {
        viewModelScope.launch { assignmentRepository.undoComplete(id) }
    }

    fun deleteAssignment(id: Long) {
        viewModelScope.launch { assignmentRepository.delete(id) }
    }

    // ── Outlook .ics 日历（第二页）───────────────────────────────────────

    val icsEvents: StateFlow<List<IcsEventEntity>> = icsRepository.events
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _icsImporting = MutableStateFlow(false)
    val icsImporting: StateFlow<Boolean> = _icsImporting.asStateFlow()

    private val _icsMessage = MutableStateFlow<String?>(null)
    val icsMessage: StateFlow<String?> = _icsMessage.asStateFlow()

    fun importIcs(uri: Uri) {
        if (_icsImporting.value) return
        viewModelScope.launch {
            _icsImporting.value = true
            runCatching { icsRepository.importFromUri(uri) }
                .onSuccess { _icsMessage.value = "导入成功：${it.total} 个事件" }
                .onFailure { _icsMessage.value = "导入失败：${it.message ?: "未知错误"}" }
            _icsImporting.value = false
        }
    }

    fun clearIcs() {
        viewModelScope.launch {
            icsRepository.clear()
            _icsMessage.value = "已清空 Outlook 日历"
        }
    }

    fun dismissIcsMessage() {
        _icsMessage.value = null
    }

    fun icsLastImportLabel(): String? = icsRepository.lastImportLabel()

    suspend fun icsOccurrencesBetween(
        windowStart: Long,
        windowEnd: Long
    ): List<IcsEngine.IcsOccurrence> = icsRepository.occurrencesBetween(windowStart, windowEnd)

    /** v2.9.14：课程详情弹窗保存强提醒开关/底色（repository 内部自动重排强提醒链）。 */
    suspend fun setIcsStrongReminder(eventId: Long, enabled: Boolean, colorHex: String?) =
        icsRepository.setStrongReminder(eventId, enabled, colorHex)

    /**
     * v2.9.14 按名管理：对同名条目批量生效——开关/颜色写实体，提醒类同时支持
     * 批量改提前量（advanceMinutes）；文案/播报/课程与日程的提前量存按名规则表。
     */
    fun saveStrongRule(
        type: String,
        name: String,
        enabled: Boolean,
        colorHex: String?,
        template: String?,
        ttsTemplate: String?,
        leadMinutes: Int?
    ) {
        viewModelScope.launch {
            val application = getApplication<com.example.focusreminder.FocusBookApplication>()
            val rules = com.example.focusreminder.core.strongreminder.StrongNameRules
            val card = com.example.focusreminder.core.strongreminder.StrongReminderCard
            val trimmedName = name.trim()
            writeEntitiesByName(application, type, trimmedName, enabled, colorHex, leadMinutes)
            // 提醒的提前量走实体 advanceMinutes，不进规则表；课程/日程进规则表
            val ruleLead = leadMinutes?.takeIf { type == card.TYPE_COURSE || type == card.TYPE_SCHEDULE }
            rules.put(
                application, type, trimmedName,
                com.example.focusreminder.core.strongreminder.StrongNameRules.Overrides(
                    template = template?.takeIf { it.isNotBlank() },
                    ttsTemplate = ttsTemplate?.takeIf { it.isNotBlank() },
                    leadMinutes = ruleLead
                )
            )
            com.example.focusreminder.core.strongreminder.StrongReminderScheduler
                .reconcileAndSchedule(application)
        }
    }

    /** 按名管理的开关行：只批量写实体（不动已存的文案/提前量规则）。 */
    fun setStrongEnabledByName(type: String, name: String, enabled: Boolean, colorHex: String?) {
        viewModelScope.launch {
            val application = getApplication<com.example.focusreminder.FocusBookApplication>()
            writeEntitiesByName(
                application, type, name.trim(), enabled, colorHex,
                leadMinutes = null
            )
            com.example.focusreminder.core.strongreminder.StrongReminderScheduler
                .reconcileAndSchedule(application)
        }
    }

    private suspend fun writeEntitiesByName(
        application: com.example.focusreminder.FocusBookApplication,
        type: String,
        trimmedName: String,
        enabled: Boolean,
        colorHex: String?,
        leadMinutes: Int?
    ) {
        val card = com.example.focusreminder.core.strongreminder.StrongReminderCard
        when (type) {
            card.TYPE_COURSE -> icsEvents.value
                .filter { it.title.trim() == trimmedName }
                .forEach { icsRepository.setStrongReminder(it.id, enabled, colorHex) }
            card.TYPE_SCHEDULE -> state.value.events
                .filter { it.title.trim() == trimmedName }
                .forEach { repository.setEventStrongReminder(it.id, enabled, colorHex) }
            card.TYPE_TODO -> activeTodos.value
                .filter { it.title.trim() == trimmedName }
                .forEach { todoRepository.setStrongReminder(it.id, enabled, colorHex) }
            card.TYPE_REMINDER -> state.value.reminders
                .filter { (it.title ?: "").trim() == trimmedName }
                .forEach {
                    reminderRepository.setStrongReminder(it.id, enabled, colorHex, leadMinutes)
                }
        }
    }

    suspend fun icsDatesInRange(startAt: Long, endAt: Long): Set<LocalDate> =
        icsRepository.occurrencesBetween(startAt, endAt)
            .map { Instant.ofEpochMilli(it.startAt).atZone(zone).toLocalDate() }
            .toSet()

    suspend fun icsConflictsForRange(
        startAt: Long,
        endAt: Long
    ): List<IcsEngine.IcsOccurrence> = icsRepository.findConflicts(startAt, endAt)

    /** 时间点（截止/提醒触发时刻）落在忙事件内部才算冲突。 */
    suspend fun icsConflictsForInstants(
        instants: List<Long>
    ): List<IcsEngine.IcsOccurrence> = icsRepository.findConflictsForInstants(instants)

    /** 待办：窗口策略按区间重叠，时间点/间隔策略按 startAt 落点判定。 */
    suspend fun icsConflictsForTodo(todo: TodoEntity): List<IcsEngine.IcsOccurrence> =
        if (todo.strategy == TodoEntity.STRATEGY_WINDOW && todo.endAt != null) {
            icsRepository.findConflicts(todo.startAt, todo.endAt!!)
        } else {
            icsRepository.findConflictsForInstants(listOf(todo.startAt))
        }

    fun saveTodo(todo: TodoEntity) {
        viewModelScope.launch { todoRepository.save(todo) }
    }

    fun completeTodo(id: Long) {
        viewModelScope.launch { todoRepository.complete(id) }
    }

    fun undoCompleteTodo(id: Long) {
        viewModelScope.launch { todoRepository.undoComplete(id) }
    }

    fun clearCompletedTodos() {
        viewModelScope.launch { todoRepository.clearCompleted() }
    }

    fun deleteTodo(id: Long) {
        viewModelScope.launch { todoRepository.delete(id) }
    }

    fun setTodoEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch { todoRepository.setEnabled(id, enabled) }
    }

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
                    repository.tasksBetween(start, end),
                    reminderRepository.occurrencesBetween(start, end)
                ) { events, tasks, occurrences ->
                    Triple(events, tasks, occurrences)
                }
            }.collect { (events, tasks, occurrences) ->
                _state.update {
                    it.copy(
                        events = events,
                        tasks = tasks,
                        reminderOccurrences = occurrences
                    )
                }
            }
        }
        viewModelScope.launch {
            repository.categories.collect { categories ->
                _state.update { it.copy(categories = categories) }
            }
        }
        viewModelScope.launch {
            reminderRepository.items.collect { reminders ->
                _state.update { it.copy(reminders = reminders) }
            }
        }
        viewModelScope.launch {
            reminderRepository.pendingOccurrences.collect { occurrences ->
                _state.update { it.copy(pendingReminderOccurrences = occurrences) }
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

    fun saveReminder(input: ReminderInput) {
        viewModelScope.launch { reminderRepository.save(input) }
    }

    fun deleteReminder(id: Long) {
        viewModelScope.launch { reminderRepository.delete(id) }
    }

    fun setReminderEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch { reminderRepository.setEnabled(id, enabled) }
    }

    /** 确认（完成）当前待确认的提醒周期；找不到待确认周期时静默忽略。 */
    fun completePendingReminder(id: Long) {
        viewModelScope.launch {
            reminderRepository.findPending(id)?.let {
                reminderRepository.complete(id, it.scheduledAt)
            }
        }
    }

    /** 延后当前待确认的提醒周期（按条目设置的延后分钟数）。 */
    fun snoozePendingReminder(id: Long) {
        viewModelScope.launch {
            reminderRepository.findPending(id)?.let {
                reminderRepository.snooze(id, it.scheduledAt)
            }
        }
    }

    /** 跳过当前待确认的提醒周期。 */
    fun skipPendingReminder(id: Long) {
        viewModelScope.launch {
            reminderRepository.findPending(id)?.let {
                reminderRepository.skip(id, it.scheduledAt)
            }
        }
    }

    fun reminderInput(item: ReminderItemEntity): ReminderInput = reminderRepository.toInput(item)

    fun reminderTitle(item: ReminderItemEntity): String =
        item.title?.takeIf { it.isNotBlank() } ?: "提醒"

    fun reminderSummary(item: ReminderItemEntity): String =
        ReminderScheduleCalculator.summary(item)

    fun reminderTimeSummary(item: ReminderItemEntity): String =
        ReminderScheduleCalculator.timeSummary(item)

    fun dayReminders(date: LocalDate): List<DayReminderItem> {
        val today = LocalDate.now()
        return _state.value.reminders
            .filter { it.enabled }
            .mapNotNull { item ->
                if (!ReminderScheduleCalculator.matchesDate(item, date)) return@mapNotNull null
                val slots = ReminderScheduleCalculator.slotsOnDate(item, date, zone)
                val displayOnly = item.timeMode == ReminderRules.TIME_DISPLAY_ONLY
                if (!displayOnly && slots.isEmpty()) return@mapNotNull null
                val rows = slots.mapNotNull { slot ->
                    occurrenceFor(item.id, slot.scheduledAt)
                }
                val status = when {
                    displayOnly -> "仅显示"
                    rows.any { it.status == ReminderOccurrenceEntity.STATUS_PENDING } -> "待确认"
                    rows.any { it.status == ReminderOccurrenceEntity.STATUS_MISSED } -> "未确认"
                    rows.isNotEmpty() && rows.all { it.status == ReminderOccurrenceEntity.STATUS_DONE } -> "已完成"
                    rows.any { it.status == ReminderOccurrenceEntity.STATUS_SKIPPED } -> "已跳过"
                    date.isBefore(today) -> "未确认"
                    else -> "计划"
                }
                val pending = _state.value.pendingReminderOccurrences
                    .firstOrNull { it.reminderId == item.id }
                DayReminderItem(
                    reminder = item,
                    times = slots.map { it.minuteOfDay },
                    status = status,
                    allDay = displayOnly,
                    nextAlertAt = pending?.nextAlertAt
                )
            }
            .sortedWith(
                compareBy<DayReminderItem>(
                    { if (it.allDay) 0 else 1 },
                    { it.times.firstOrNull() ?: 0 }
                )
            )
    }

    fun reminderDatesInVisibleRange(): Set<LocalDate> {
        val start = _state.value.month.atDay(1).minusDays(7)
        val end = _state.value.month.plusMonths(1).atDay(1).plusDays(6)
        val result = mutableSetOf<LocalDate>()
        _state.value.reminders.filter { it.enabled }.forEach { item ->
            val hasTime = item.timeMode == ReminderRules.TIME_DISPLAY_ONLY ||
                ReminderScheduleCalculator.timesOfDay(item).isNotEmpty()
            if (!hasTime) return@forEach
            var date = start
            while (!date.isAfter(end)) {
                if (ReminderScheduleCalculator.matchesDate(item, date)) {
                    result += date
                }
                date = date.plusDays(1)
            }
        }
        return result
    }

    fun reminderOverview(): List<ReminderOverviewItem> {
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        return _state.value.reminders.map { item ->
            val pending = _state.value.pendingReminderOccurrences
                .firstOrNull { it.reminderId == item.id }
            val latest = (_state.value.reminderOccurrences +
                _state.value.pendingReminderOccurrences)
                .filter { it.reminderId == item.id }
                .maxByOrNull { it.scheduledAt }
            val next = ReminderScheduleCalculator.nextSlot(item, now, zone)
            val nextDisplayDate = if (item.timeMode == ReminderRules.TIME_DISPLAY_ONLY) {
                ReminderScheduleCalculator.nextDisplayDate(item, LocalDate.now())
            } else {
                null
            }
            val nextAt = pending?.nextAlertAt
                ?: next?.scheduledAt
                ?: nextDisplayDate?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
                ?: latest?.scheduledAt
            val nextDate = nextAt?.let {
                Instant.ofEpochMilli(it).atZone(zone).toLocalDate()
            }
            val status = when {
                !item.enabled -> "已停用"
                pending != null -> "待确认"
                item.timeMode == ReminderRules.TIME_DISPLAY_ONLY -> "仅显示"
                next != null -> "计划"
                latest?.status == ReminderOccurrenceEntity.STATUS_DONE -> "已完成"
                latest?.status == ReminderOccurrenceEntity.STATUS_MISSED -> "未确认"
                latest?.status == ReminderOccurrenceEntity.STATUS_SKIPPED -> "已跳过"
                else -> "已结束"
            }
            ReminderOverviewItem(
                reminderId = item.id,
                title = reminderTitle(item),
                notes = item.notes,
                enabled = item.enabled,
                status = status,
                nextTriggerAt = nextAt,
                isToday = nextDate == today,
                isPast = nextDate?.isBefore(today)
                    ?: (status in setOf("已完成", "未确认", "已跳过", "已结束"))
            )
        }.sortedWith(compareBy({ !it.enabled }, { it.nextTriggerAt ?: Long.MAX_VALUE }))
    }

    suspend fun search(filters: CalendarSearchFilters): List<CalendarSearchResult> =
        withContext(Dispatchers.IO) {
            CalendarSearchEngine.search(
                events = repository.allEvents(),
                tasks = repository.allTasks(),
                reminders = reminderRepository.loadAll(),
                occurrences = reminderRepository.allOccurrences(),
                categories = _state.value.categories,
                todos = todoRepository.loadAll(),
                filters = filters,
                zone = zone
            )
        }

    private fun occurrenceFor(
        reminderId: Long,
        scheduledAt: Long
    ): ReminderOccurrenceEntity? {
        val state = _state.value
        return state.reminderOccurrences.firstOrNull {
            it.reminderId == reminderId && it.scheduledAt == scheduledAt
        } ?: state.pendingReminderOccurrences.firstOrNull {
            it.reminderId == reminderId && it.scheduledAt == scheduledAt
        }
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
