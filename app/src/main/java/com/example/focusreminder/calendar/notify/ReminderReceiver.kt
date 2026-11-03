package com.example.focusreminder.calendar.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.calendar.data.ReminderRepository
import com.example.focusreminder.calendar.data.ReminderRules
import com.example.focusreminder.core.database.ReminderItemEntity
import com.example.focusreminder.core.database.ReminderOccurrenceEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? FocusBookApplication ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_FIRE -> handleFire(context, app.container.reminderRepository, intent)
                    ACTION_COMPLETE -> handleComplete(app.container.reminderRepository, intent)
                    ACTION_SKIP -> handleSkip(app.container.reminderRepository, intent)
                    ACTION_SNOOZE, ACTION_DISMISS -> handleSnooze(
                        app.container.reminderRepository,
                        intent
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handleFire(
        context: Context,
        repository: ReminderRepository,
        intent: Intent
    ) {
        val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        if (reminderId <= 0L) return
        val item = repository.find(reminderId) ?: run {
            ReminderNotification.cancel(context, reminderId)
            return
        }
        if (!item.enabled || item.timeMode == ReminderRules.TIME_DISPLAY_ONLY) {
            ReminderNotification.cancel(context, reminderId)
            return
        }
        val scheduledAt = intent.getLongExtra(EXTRA_SCHEDULED_AT, 0L)
        val kind = intent.getStringExtra(EXTRA_ALARM_KIND)
        if (scheduledAt <= 0L || kind == null) {
            repository.scheduleForItem(item)
            return
        }
        val now = System.currentTimeMillis()
        when (kind) {
            ReminderRules.ALARM_FIRST -> handleFirst(context, repository, item, scheduledAt, now)
            ReminderRules.ALARM_PENDING -> handlePending(context, repository, item, scheduledAt, now)
            else -> repository.scheduleForItem(item)
        }
    }

    private suspend fun handleFirst(
        context: Context,
        repository: ReminderRepository,
        item: ReminderItemEntity,
        scheduledAt: Long,
        now: Long
    ) {
        val previous = repository.findPending(item.id)
        if (previous != null && previous.scheduledAt < scheduledAt) {
            repository.markMissedAndCancel(previous)
        }
        if (previous != null && previous.scheduledAt == scheduledAt &&
            previous.status == ReminderOccurrenceEntity.STATUS_PENDING
        ) {
            handlePending(context, repository, item, scheduledAt, now)
            return
        }
        val canAdvance = item.timeMode == ReminderRules.TIME_TIMES &&
            item.advanceMinutes > 0 &&
            now < scheduledAt
        val phase = if (canAdvance) {
            ReminderOccurrenceEntity.PHASE_ADVANCE
        } else {
            ReminderOccurrenceEntity.PHASE_ON_TIME
        }
        val nextAlertAt = if (canAdvance) {
            scheduledAt
        } else {
            now + item.snoozeMinutes * 60_000L
        }
        val occurrence = repository.ensureOccurrence(
            item = item,
            scheduledAt = scheduledAt,
            phase = phase,
            nextAlertAt = nextAlertAt
        )
        if (occurrence.status != ReminderOccurrenceEntity.STATUS_PENDING) {
            repository.scheduleForItem(item)
            return
        }
        val updated = occurrence.copy(
            phase = phase,
            lastAlertAt = now,
            nextAlertAt = nextAlertAt,
            updatedAt = now
        )
        repository.updateOccurrence(updated)
        ReminderNotification.post(
            context = context,
            item = item,
            occurrence = updated,
            kind = if (canAdvance) ReminderNotification.KIND_ADVANCE
            else ReminderNotification.KIND_ON_TIME
        )
        repository.scheduleForItem(item)
    }

    private suspend fun handlePending(
        context: Context,
        repository: ReminderRepository,
        item: ReminderItemEntity,
        scheduledAt: Long,
        now: Long
    ) {
        val occurrence = repository.findOccurrence(item.id, scheduledAt)
            ?: repository.findPending(item.id)
            ?: run {
                repository.scheduleForItem(item)
                return
            }
        if (occurrence.status != ReminderOccurrenceEntity.STATUS_PENDING) {
            repository.scheduleForItem(item)
            return
        }
        if (occurrence.nextAlertAt != null && now + 2_000L < occurrence.nextAlertAt!!) {
            repository.scheduleForItem(item)
            return
        }
        when (occurrence.phase) {
            ReminderOccurrenceEntity.PHASE_ADVANCE -> {
                val updated = occurrence.copy(
                    phase = ReminderOccurrenceEntity.PHASE_ON_TIME,
                    lastAlertAt = now,
                    nextAlertAt = now + item.snoozeMinutes * 60_000L,
                    updatedAt = now
                )
                repository.updateOccurrence(updated)
                ReminderNotification.post(
                    context = context,
                    item = item,
                    occurrence = updated,
                    kind = ReminderNotification.KIND_ON_TIME
                )
                repository.scheduleForItem(item)
            }

            else -> postRepeatOrFinal(context, repository, item, occurrence, now)
        }
    }

    private suspend fun postRepeatOrFinal(
        context: Context,
        repository: ReminderRepository,
        item: ReminderItemEntity,
        occurrence: ReminderOccurrenceEntity,
        now: Long
    ) {
        val finite = item.maxSnooze >= 0
        if (finite && occurrence.repeatCount >= item.maxSnooze) {
            repository.updateOccurrence(
                occurrence.copy(
                    status = ReminderOccurrenceEntity.STATUS_MISSED,
                    nextAlertAt = null,
                    lastAlertAt = now,
                    updatedAt = now
                )
            )
            ReminderNotification.post(
                context = context,
                item = item,
                occurrence = occurrence,
                kind = ReminderNotification.KIND_FINAL
            )
            repository.scheduleNextForItem(item, now)
            return
        }
        val nextCount = occurrence.repeatCount + 1
        val updated = occurrence.copy(
            phase = ReminderOccurrenceEntity.PHASE_REPEAT,
            repeatCount = nextCount,
            lastAlertAt = now,
            nextAlertAt = now + item.snoozeMinutes * 60_000L,
            updatedAt = now
        )
        repository.updateOccurrence(updated)
        ReminderNotification.post(
            context = context,
            item = item,
            occurrence = updated,
            kind = ReminderNotification.KIND_REPEAT
        )
        repository.scheduleForItem(item)
    }

    private suspend fun handleComplete(repository: ReminderRepository, intent: Intent) {
        val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        val scheduledAt = intent.getLongExtra(EXTRA_SCHEDULED_AT, 0L)
        if (reminderId > 0L && scheduledAt > 0L) {
            repository.complete(reminderId, scheduledAt)
        } else {
            repository.findPending(reminderId)?.let {
                repository.complete(reminderId, it.scheduledAt)
            }
        }
    }

    private suspend fun handleSkip(repository: ReminderRepository, intent: Intent) {
        val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        val scheduledAt = intent.getLongExtra(EXTRA_SCHEDULED_AT, 0L)
        if (reminderId > 0L && scheduledAt > 0L) {
            repository.skip(reminderId, scheduledAt)
        } else {
            repository.findPending(reminderId)?.let {
                repository.skip(reminderId, it.scheduledAt)
            }
        }
    }

    private suspend fun handleSnooze(repository: ReminderRepository, intent: Intent) {
        val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        val scheduledAt = intent.getLongExtra(EXTRA_SCHEDULED_AT, 0L)
        if (reminderId > 0L && scheduledAt > 0L) {
            repository.snooze(reminderId, scheduledAt)
        } else {
            repository.findPending(reminderId)?.let {
                repository.snooze(reminderId, it.scheduledAt)
            }
        }
    }

    companion object {
        const val ACTION_FIRE = "com.example.focusreminder.reminder.ACTION_FIRE"
        const val ACTION_COMPLETE = "com.example.focusreminder.reminder.ACTION_COMPLETE"
        const val ACTION_SNOOZE = "com.example.focusreminder.reminder.ACTION_SNOOZE"
        const val ACTION_SKIP = "com.example.focusreminder.reminder.ACTION_SKIP"
        const val ACTION_DISMISS = "com.example.focusreminder.reminder.ACTION_DISMISS"

        const val EXTRA_REMINDER_ID = "reminder_id"
        const val EXTRA_SCHEDULED_AT = "scheduled_at"
        const val EXTRA_ALARM_KIND = "alarm_kind"
        const val EXTRA_NOTIFICATION_ID = "notification_id"
    }
}
