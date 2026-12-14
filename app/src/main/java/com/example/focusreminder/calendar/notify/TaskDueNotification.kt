package com.example.focusreminder.calendar.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.assignment.data.AssignmentLogic
import com.example.focusreminder.core.database.CalendarTaskEntity
import com.example.focusreminder.core.notification.NotificationIds
import com.example.focusreminder.core.notification.NotificationRules
import com.example.focusreminder.core.notification.PageDisplayConfig

/**
 * 截止到点的一次性强提醒（v2.9.11）：勾了「进常驻汇总」且没设提前提醒的截止，
 * 到点撤常驻后在此补弹一次（横幅响铃，可划掉，不重发——与作业到点行为一致）。
 * 渠道独立于作业的 assignment_due（渠道名系统固化，避免「作业截止提醒」名不副实）。
 */
object TaskDueNotification {

    const val CHANNEL_ID = "task_due"

    fun post(context: Context, task: CalendarTaskEntity) {
        // 日历页「隐藏·静默」时只停弹窗：撤常驻等状态行为由调用方照常，数据不动。
        if (PageDisplayConfig.isDisturbancePaused(context, PageDisplayConfig.Page.CALENDAR)) return
        // v2.11.0 通知规则：截止总开关关=到点补弹停发（提前提醒行闸在 CalendarReminderReceiver）。
        if (!NotificationRules.load(context).taskDue) return
        val dueAt = task.dueAt ?: return
        ensureChannel(context)
        val notificationId = NotificationIds.taskDueNotificationId(task.id)
        val text = "截止 ${AssignmentLogic.formatDue(dueAt)}，去日历页处理"
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("已截止：${task.title}")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openIntent(context))
            .build()
        try {
            val manager = NotificationManagerCompat.from(context)
            manager.cancel(notificationId)
            manager.notify(notificationId, notification)
        } catch (_: SecurityException) {
            // 未授予通知权限时静默失败
        }
    }

    fun cancel(context: Context, taskId: Long) {
        NotificationManagerCompat.from(context)
            .cancel(NotificationIds.taskDueNotificationId(taskId))
    }

    private fun openIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, ComposeShellActivity::class.java).apply {
                putExtra(ComposeShellActivity.EXTRA_ROUTE, "calendar")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "截止到点提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "截止时间到点的一次性强提醒"
            }
        )
    }
}
