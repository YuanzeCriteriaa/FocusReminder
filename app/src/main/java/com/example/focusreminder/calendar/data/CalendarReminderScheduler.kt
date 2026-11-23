package com.example.focusreminder.calendar.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.focusreminder.calendar.notify.CalendarReminderReceiver
import com.example.focusreminder.core.database.CalendarReminderEntity
import com.example.focusreminder.core.notification.QuietHours

object CalendarReminderScheduler {

    fun schedule(context: Context, reminder: CalendarReminderEntity) {
        val desiredAt = reminder.absoluteAt ?: return
        if (desiredAt <= System.currentTimeMillis()) return
        // 免扰时段内到点的提醒顺延到时段结束再发。
        // 截止（TASK，v2.9.11 定稿）不适用免扰，到点原点触发；日程（EVENT）照旧顺延。
        val triggerAt = if (reminder.itemType == CalendarRepository.ITEM_TASK) {
            desiredAt
        } else {
            QuietHours.adjustFireAt(QuietHours.load(context), desiredAt)
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = firePendingIntent(context, reminder)

        try {
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarmManager.canScheduleExactAlarms()
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
        }
    }

    fun cancel(context: Context, reminder: CalendarReminderEntity) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(firePendingIntent(context, reminder))
    }

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return alarmManager.canScheduleExactAlarms()
    }

    private fun firePendingIntent(
        context: Context,
        reminder: CalendarReminderEntity
    ): PendingIntent {
        val intent = Intent(context, CalendarReminderReceiver::class.java).apply {
            action = CalendarReminderReceiver.ACTION_FIRE
            putExtra(CalendarReminderReceiver.EXTRA_REMINDER_ID, reminder.id)
            putExtra(CalendarReminderReceiver.EXTRA_ITEM_TYPE, reminder.itemType)
            putExtra(CalendarReminderReceiver.EXTRA_ITEM_ID, reminder.itemId)
        }
        return PendingIntent.getBroadcast(
            context,
            reminder.id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
