package com.example.focusreminder.core.notification

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.focusreminder.DetectionHelper
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.calendar.notify.CalendarReminderReceiver
import com.example.focusreminder.calendar.notify.ReminderNotification
import com.example.focusreminder.focus.service.HealthCheckReceiver
import com.example.focusreminder.todo.notify.TodoNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 强提醒的"划掉重发"兜底。
 *
 * 提醒类通知均为 ongoing，正常情况下无法划掉；但 Android 14+ 允许用户
 * 划掉 ongoing 通知。deleteIntent 只携带最小 ID 数据（旧实现把整个
 * Notification 对象塞进 PendingIntent，容易触发 TransactionTooLargeException，
 * 导致划掉后不恢复），receiver 收到后按通知族从数据库/状态重建再发。
 * 程序化 cancel 不触发 deleteIntent，因此进 APP 的清理不会被重发干扰。
 */
class StickyRepostReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == null || !intent.action!!.startsWith(ACTION_PREFIX)) return
        val app = context.applicationContext as? FocusBookApplication ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_REPOST_REMINDER -> ReminderNotification.repost(
                        context,
                        intent.getLongExtra(EXTRA_REMINDER_ID, -1L),
                        intent.getLongExtra(EXTRA_SCHEDULED_AT, 0L)
                    )

                    ACTION_REPOST_CALENDAR -> CalendarReminderReceiver.repost(
                        context,
                        intent.getLongExtra(EXTRA_CALENDAR_REMINDER_ID, -1L),
                        intent.getStringExtra(EXTRA_ITEM_TYPE),
                        intent.getLongExtra(EXTRA_ITEM_ID, -1L)
                    )

                    ACTION_REPOST_TODO -> TodoNotification.repost(
                        context,
                        intent.getLongExtra(EXTRA_TODO_ID, -1L)
                    )

                    ACTION_REPOST_FOCUS -> DetectionHelper.repostStrongAlert(
                        context,
                        intent.getLongExtra(EXTRA_RULE_ID, -1L)
                    )

                    ACTION_REPOST_ASSIGNMENT ->
                        com.example.focusreminder.assignment.notify.AssignmentNotification
                            .repostSummary(context)

                    ACTION_REPOST_HEALTH -> HealthCheckReceiver.runCheck(context)
                }
            } catch (e: Exception) {
                Log.w(TAG, "划掉重发失败", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "StickyRepost"

        private const val ACTION_PREFIX = "com.example.focusreminder.ACTION_STICKY_REPOST"
        const val ACTION_REPOST_REMINDER = "${ACTION_PREFIX}_REMINDER"
        const val ACTION_REPOST_CALENDAR = "${ACTION_PREFIX}_CALENDAR"
        const val ACTION_REPOST_TODO = "${ACTION_PREFIX}_TODO"
        const val ACTION_REPOST_FOCUS = "${ACTION_PREFIX}_FOCUS"
        const val ACTION_REPOST_HEALTH = "${ACTION_PREFIX}_HEALTH"
        const val ACTION_REPOST_ASSIGNMENT = "${ACTION_PREFIX}_ASSIGNMENT"

        const val EXTRA_NOTIFICATION_ID = "notification_id"
        const val EXTRA_REMINDER_ID = "reminder_id"
        const val EXTRA_SCHEDULED_AT = "scheduled_at"
        const val EXTRA_CALENDAR_REMINDER_ID = "calendar_reminder_id"
        const val EXTRA_ITEM_TYPE = "item_type"
        const val EXTRA_ITEM_ID = "item_id"
        const val EXTRA_TODO_ID = "todo_id"
        const val EXTRA_RULE_ID = "rule_id"

        /**
         * 构造只带最小 ID 数据的 deleteIntent；显示内容不在 intent 里携带，
         * 由 receiver 按通知族重建。requestCode 用通知 ID，各段互不重叠。
         */
        fun deleteIntent(
            context: Context,
            action: String,
            notificationId: Int,
            extras: Intent.() -> Unit = {}
        ): PendingIntent {
            val intent = Intent(context, StickyRepostReceiver::class.java).apply {
                this.action = action
                putExtra(EXTRA_NOTIFICATION_ID, notificationId)
                extras()
            }
            return PendingIntent.getBroadcast(
                context,
                notificationId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
