package com.example.focusreminder.calendar.data

import android.content.Context
import com.example.focusreminder.calendar.notify.ReminderNotification
import com.example.focusreminder.core.database.ReminderItemDao
import com.example.focusreminder.core.database.ReminderItemEntity
import com.example.focusreminder.core.database.ReminderOccurrenceDao
import com.example.focusreminder.core.database.ReminderOccurrenceEntity
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.Flow

class ReminderRepository(
    private val context: Context,
    private val itemDao: ReminderItemDao,
    private val occurrenceDao: ReminderOccurrenceDao,
    private val zone: ZoneId = ZoneId.systemDefault()
) {

    val items: Flow<List<ReminderItemEntity>> = itemDao.observeAll()
    val pendingOccurrences: Flow<List<ReminderOccurrenceEntity>> = occurrenceDao.observePending()

    fun occurrencesBetween(start: Long, end: Long): Flow<List<ReminderOccurrenceEntity>> =
        occurrenceDao.observeBetween(start, end)

    suspend fun loadAll(): List<ReminderItemEntity> = itemDao.loadAll()

    suspend fun allOccurrences(): List<ReminderOccurrenceEntity> = occurrenceDao.loadAll()

    suspend fun find(id: Long): ReminderItemEntity? = itemDao.findById(id)

    /** v2.9.14 按名管理：定点改单条提醒的强提醒开关/底色/提前量，改后重排。 */
    suspend fun setStrongReminder(
        id: Long,
        enabled: Boolean,
        colorHex: String?,
        advanceMinutes: Int? = null
    ) {
        val existing = itemDao.findById(id) ?: return
        val updated = existing.copy(
            strongReminderEnabled = enabled,
            strongReminderColor = colorHex,
            advanceMinutes = advanceMinutes ?: existing.advanceMinutes
        )
        itemDao.update(updated)
        scheduleForItem(updated)
    }

    suspend fun save(input: ReminderInput): Long {
        val now = System.currentTimeMillis()
        val existing = input.id.takeIf { it > 0L }?.let { itemDao.findById(it) }
        val entity = ReminderItemEntity(
            id = existing?.id ?: 0L,
            title = input.title.trim().ifBlank { null },
            notes = input.notes.trim().ifBlank { null },
            dateMode = input.dateMode,
            startDate = input.startDate.toString(),
            endDate = input.endDate?.toString(),
            recurrenceType = input.recurrenceType,
            recurrenceWeekdays = input.recurrenceWeekdays.sorted().joinToString(","),
            intervalValue = input.intervalValue.coerceAtLeast(1),
            timeMode = input.timeMode,
            timeMinutes = if (input.timeMode == ReminderRules.TIME_TIMES) {
                input.timesOfDay.distinct().sorted().take(ReminderRules.MAX_TIMES)
                    .joinToString(",")
            } else {
                null
            },
            intervalStartMinute = input.intervalStartMinute.coerceIn(0, 24 * 60 - 1),
            intervalEndMinute = input.intervalEndMinute.coerceIn(0, 24 * 60 - 1),
            intervalMinutes = input.intervalMinutes.coerceAtLeast(5),
            advanceMinutes = input.advanceMinutes.coerceAtLeast(0),
            snoozeMinutes = input.snoozeMinutes.coerceAtLeast(1),
            maxSnooze = input.maxSnooze,
            dismissMode = input.dismissMode,
            enabled = input.enabled,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            syncId = existing?.syncId ?: UUID.randomUUID().toString(),
            strongReminderEnabled = input.strongReminderEnabled,
            strongReminderColor = input.strongReminderColor
        )
        val id = if (existing == null) {
            itemDao.insert(entity)
        } else {
            cancelRuntime(existing.id)
            occurrenceDao.markAllPendingMissed(existing.id, now)
            occurrenceDao.deleteFrom(existing.id, now)
            itemDao.update(entity)
            existing.id
        }
        val saved = entity.copy(id = id)
        if (saved.enabled) scheduleForItem(saved) else cancelRuntime(saved.id)
        return id
    }

    suspend fun delete(id: Long) {
        cancelRuntime(id)
        occurrenceDao.deleteForReminder(id)
        itemDao.deleteById(id)
    }

    suspend fun setEnabled(id: Long, enabled: Boolean) {
        val now = System.currentTimeMillis()
        if (!enabled) {
            cancelRuntime(id)
            occurrenceDao.markAllPendingMissed(id, now)
        } else {
            occurrenceDao.deleteFrom(id, now)
        }
        itemDao.setEnabled(id, enabled, now)
        val item = itemDao.findById(id) ?: return
        if (enabled) scheduleForItem(item)
    }

    suspend fun rescheduleAll() {
        val now = System.currentTimeMillis()
        itemDao.loadAll().forEach { item ->
            if (!item.enabled || item.timeMode == ReminderRules.TIME_DISPLAY_ONLY) {
                cancelAlarm(item.id)
            } else {
                // 清理已经过期的待确认行，避免重启后堆积。
                occurrenceDao.loadPending()
                    .filter { it.reminderId == item.id && it.nextAlertAt != null && it.nextAlertAt!! < now - 24 * 60 * 60 * 1000L }
                    .forEach { occurrenceDao.markMissed(it.id, now) }
                scheduleForItem(item)
            }
        }
    }

    suspend fun findPending(reminderId: Long): ReminderOccurrenceEntity? =
        occurrenceDao.findPending(reminderId)

    /** 全部待确认 occurrence（强提醒补发的在场检查用）。 */
    suspend fun loadPendingOccurrences(): List<ReminderOccurrenceEntity> =
        occurrenceDao.loadPending()

    suspend fun findOccurrence(reminderId: Long, scheduledAt: Long): ReminderOccurrenceEntity? =
        occurrenceDao.find(reminderId, scheduledAt)

    suspend fun ensureOccurrence(
        item: ReminderItemEntity,
        scheduledAt: Long,
        phase: String,
        nextAlertAt: Long?
    ): ReminderOccurrenceEntity {
        val now = System.currentTimeMillis()
        val existing = occurrenceDao.find(item.id, scheduledAt)
        if (existing != null) {
            if (existing.status != ReminderOccurrenceEntity.STATUS_PENDING) {
                val reset = existing.copy(
                    phase = phase,
                    status = ReminderOccurrenceEntity.STATUS_PENDING,
                    repeatCount = 0,
                    nextAlertAt = nextAlertAt,
                    lastAlertAt = null,
                    completedAt = null,
                    updatedAt = now
                )
                occurrenceDao.update(reset)
                return reset
            }
            return existing
        }
        val occurrence = ReminderOccurrenceEntity(
            reminderId = item.id,
            scheduledAt = scheduledAt,
            phase = phase,
            status = ReminderOccurrenceEntity.STATUS_PENDING,
            repeatCount = 0,
            nextAlertAt = nextAlertAt,
            lastAlertAt = null,
            completedAt = null,
            createdAt = now,
            updatedAt = now
        )
        occurrenceDao.insertIgnore(occurrence)
        return occurrenceDao.find(item.id, scheduledAt) ?: occurrence
    }

    suspend fun updateOccurrence(occurrence: ReminderOccurrenceEntity) {
        occurrenceDao.update(occurrence.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun complete(reminderId: Long, scheduledAt: Long) {
        val occurrence = occurrenceDao.find(reminderId, scheduledAt) ?: return
        val now = System.currentTimeMillis()
        occurrenceDao.setFinished(
            id = occurrence.id,
            status = ReminderOccurrenceEntity.STATUS_DONE,
            completedAt = now,
            updatedAt = now
        )
        ReminderNotification.cancel(context, reminderId)
        val item = itemDao.findById(reminderId) ?: return
        scheduleNextForItem(item, maxOf(now, scheduledAt + 1_000L))
    }

    suspend fun skip(reminderId: Long, scheduledAt: Long) {
        val occurrence = occurrenceDao.find(reminderId, scheduledAt) ?: return
        val now = System.currentTimeMillis()
        occurrenceDao.setFinished(
            id = occurrence.id,
            status = ReminderOccurrenceEntity.STATUS_SKIPPED,
            completedAt = now,
            updatedAt = now
        )
        ReminderNotification.cancel(context, reminderId)
        val item = itemDao.findById(reminderId) ?: return
        scheduleNextForItem(item, maxOf(now, scheduledAt + 1_000L))
    }

    suspend fun snooze(reminderId: Long, scheduledAt: Long) {
        val occurrence = occurrenceDao.find(reminderId, scheduledAt) ?: return
        val item = itemDao.findById(reminderId) ?: return
        val now = System.currentTimeMillis()
        occurrenceDao.update(
            occurrence.copy(
                phase = ReminderOccurrenceEntity.PHASE_REPEAT,
                nextAlertAt = now + item.snoozeMinutes * 60_000L,
                updatedAt = now
            )
        )
        ReminderNotification.cancel(context, reminderId)
        scheduleForItem(item)
    }

    suspend fun markMissedAndCancel(occurrence: ReminderOccurrenceEntity) {
        occurrenceDao.markMissed(occurrence.id, System.currentTimeMillis())
        ReminderNotification.cancel(context, occurrence.reminderId)
    }

    suspend fun scheduleForItem(item: ReminderItemEntity) {
        cancelAlarm(item.id)
        if (!item.enabled || item.timeMode == ReminderRules.TIME_DISPLAY_ONLY) return
        val plan = planAlarm(item, System.currentTimeMillis()) ?: return
        ReminderScheduler.schedule(context, item, plan)
    }

    suspend fun scheduleNextForItem(item: ReminderItemEntity, afterMillis: Long) {
        cancelAlarm(item.id)
        if (!item.enabled || item.timeMode == ReminderRules.TIME_DISPLAY_ONLY) return
        val next = ReminderScheduleCalculator.nextSlot(item, afterMillis, zone) ?: return
        val firstAlert = ReminderScheduleCalculator.firstAlertAt(item, next.scheduledAt)
        val plan = ReminderAlarmPlan(
            triggerAt = maxOf(firstAlert, System.currentTimeMillis() + 1_000L),
            kind = ReminderRules.ALARM_FIRST,
            scheduledAt = next.scheduledAt
        )
        ReminderScheduler.schedule(context, item, plan)
    }

    suspend fun planAlarm(item: ReminderItemEntity, now: Long): ReminderAlarmPlan? {
        if (!item.enabled || item.timeMode == ReminderRules.TIME_DISPLAY_ONLY) return null
        val pending = occurrenceDao.findPending(item.id)
        val nextNew = if (pending != null) {
            ReminderScheduleCalculator.nextSlotAfter(item, pending.scheduledAt, zone)
        } else {
            ReminderScheduleCalculator.nextSlot(item, now, zone)
        }
        val newFirst = nextNew?.let { ReminderScheduleCalculator.firstAlertAt(item, it.scheduledAt) }
        val pendingAt = pending?.nextAlertAt?.takeIf { it > 0L }
        return when {
            pendingAt != null && (newFirst == null || pendingAt <= newFirst) -> {
                ReminderAlarmPlan(
                    triggerAt = maxOf(pendingAt, now + 1_000L),
                    kind = ReminderRules.ALARM_PENDING,
                    scheduledAt = pending!!.scheduledAt
                )
            }

            nextNew != null -> {
                ReminderAlarmPlan(
                    triggerAt = maxOf(newFirst ?: nextNew.scheduledAt, now + 1_000L),
                    kind = ReminderRules.ALARM_FIRST,
                    scheduledAt = nextNew.scheduledAt
                )
            }

            pendingAt != null -> {
                ReminderAlarmPlan(
                    triggerAt = maxOf(pendingAt, now + 1_000L),
                    kind = ReminderRules.ALARM_PENDING,
                    scheduledAt = pending!!.scheduledAt
                )
            }

            else -> null
        }
    }

    fun toInput(item: ReminderItemEntity): ReminderInput = ReminderInput(
        id = item.id,
        title = item.title.orEmpty(),
        notes = item.notes.orEmpty(),
        dateMode = item.dateMode,
        startDate = ReminderScheduleCalculator.parseDate(item.startDate) ?: LocalDate.now(),
        endDate = ReminderScheduleCalculator.parseDate(item.endDate),
        recurrenceType = item.recurrenceType,
        recurrenceWeekdays = ReminderRules.parseWeekdays(item.recurrenceWeekdays),
        intervalValue = item.intervalValue.coerceAtLeast(1),
        timeMode = item.timeMode,
        timesOfDay = ReminderScheduleCalculator.timesOfDay(item),
        intervalStartMinute = item.intervalStartMinute ?: 8 * 60,
        intervalEndMinute = item.intervalEndMinute ?: 22 * 60,
        intervalMinutes = item.intervalMinutes ?: 120,
        advanceMinutes = item.advanceMinutes,
        snoozeMinutes = item.snoozeMinutes,
        maxSnooze = item.maxSnooze,
        dismissMode = item.dismissMode,
        enabled = item.enabled,
        strongReminderEnabled = item.strongReminderEnabled,
        strongReminderColor = item.strongReminderColor
    )

    fun notificationId(itemId: Long): Int = ReminderNotification.notificationId(itemId)

    private fun cancelAlarm(itemId: Long) {
        ReminderScheduler.cancel(context, itemId)
    }

    private fun cancelRuntime(itemId: Long) {
        cancelAlarm(itemId)
        ReminderNotification.cancel(context, itemId)
    }
}
