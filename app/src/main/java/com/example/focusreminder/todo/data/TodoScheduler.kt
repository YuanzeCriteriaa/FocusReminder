package com.example.focusreminder.todo.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.focusreminder.core.notification.QuietHours
import com.example.focusreminder.todo.notify.TodoReceiver

/** 代办精确闹钟调度；触发时刻若落在免扰时段则顺延到时段结束。 */
object TodoScheduler {

    fun schedule(context: Context, todoId: Long, fireAt: Long) {
        if (fireAt <= System.currentTimeMillis()) return
        val triggerAt = QuietHours.adjustFireAt(QuietHours.load(context), fireAt)

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarmManager.canScheduleExactAlarms()
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    firePendingIntent(context, todoId)
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    firePendingIntent(context, todoId)
                )
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                firePendingIntent(context, todoId)
            )
        }
    }

    fun cancel(context: Context, todoId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(firePendingIntent(context, todoId))
    }

    private fun firePendingIntent(context: Context, todoId: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            todoId.toInt().coerceAtMost(Int.MAX_VALUE),
            Intent(context, TodoReceiver::class.java).apply {
                action = TodoReceiver.ACTION_FIRE
                putExtra(TodoReceiver.EXTRA_TODO_ID, todoId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}
