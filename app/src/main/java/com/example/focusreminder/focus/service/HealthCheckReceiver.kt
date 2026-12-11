package com.example.focusreminder.focus.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.DetectionHelper
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.MonitorAccessibilityService
import com.example.focusreminder.MonitorState
import com.example.focusreminder.SessionStore
import com.example.focusreminder.calendar.data.ReminderRules
import com.example.focusreminder.calendar.notify.ReminderNotification
import com.example.focusreminder.core.database.TodoEntity
import com.example.focusreminder.core.notification.NotificationIds
import com.example.focusreminder.core.notification.PageDisplayConfig
import com.example.focusreminder.core.notification.StickyRepostReceiver
import com.example.focusreminder.todo.notify.TodoNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 无障碍服务被系统杀掉时，只发健康告警，不做 UsageStats 自动检测。
 * 心跳恢复后自动取消告警。
 *
 * 同时承担强提醒补发的双保险：每 60s 检查活跃强提醒是否在场，
 * 被用户/系统清掉而 deleteIntent 未生效时补发（见 repostMissingStrongReminders）。
 */
class HealthCheckReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? FocusBookApplication ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                runCheck(context)
            } catch (e: Exception) {
                Log.w(TAG, "健康检查失败", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_PERMISSIONS = "open_permissions"
        private const val CHANNEL_ID = "monitor_health"
        private const val STALE_THRESHOLD_MS = 70_000L
        private const val TAG = "HealthCheck"

        suspend fun runCheck(context: Context) {
            runHealthAlert(context)
            // APP 在前台时跳过补发：进 APP 的 onResume 已统一清理强提醒，
            // 补发会让刚被清掉的通知立刻弹回。
            if (ComposeShellActivity.isForeground) return
            runCatching { repostMissingStrongReminders(context) }
                .onFailure { Log.w(TAG, "强提醒补发失败", it) }
        }

        private fun runHealthAlert(context: Context) {
            val now = System.currentTimeMillis()
            val state = MonitorState(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            if (!state.enabled || state.pausedUntil > now) {
                nm.cancel(NotificationIds.HEALTH)
                return
            }
            // 监控页「隐藏·静默」（v2.9.21）：健康告警属监控页打扰，撤下不再挂。
            if (PageDisplayConfig.isDisturbancePaused(context, PageDisplayConfig.Page.MONITOR)) {
                nm.cancel(NotificationIds.HEALTH)
                return
            }

            val lastHeartbeat = MonitorAccessibilityService.getLastHeartbeat(context)
            val enabledAt = state.enabledAt
            if (enabledAt == 0L) {
                state.enabledAt = now
            }
            val reference = if (lastHeartbeat > 0L) lastHeartbeat else enabledAt

            val stale = reference > 0L && now - reference > STALE_THRESHOLD_MS
            if (!stale) {
                nm.cancel(NotificationIds.HEALTH)
                return
            }

            val pi = PendingIntent.getActivity(
                context,
                NotificationIds.HEALTH,
                Intent(context, ComposeShellActivity::class.java).apply {
                    putExtra(EXTRA_OPEN_PERMISSIONS, true)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "检测健康",
                        NotificationManager.IMPORTANCE_DEFAULT
                    )
                )
                Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }

            val notification = builder
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle("时账检测已停止")
                .setContentText("点此重新开启无障碍服务")
                .setStyle(
                    Notification.BigTextStyle()
                        .bigText("检测心跳已超过 70 秒未更新，点此重新开启无障碍服务。")
                )
                .setContentIntent(pi)
                // 强提醒：不可划掉，只能进入 APP 结束
                .setOngoing(true)
                .setAutoCancel(false)
                .build()
            notification.deleteIntent = StickyRepostReceiver.deleteIntent(
                context,
                StickyRepostReceiver.ACTION_REPOST_HEALTH,
                NotificationIds.HEALTH
            )
            nm.notify(NotificationIds.HEALTH, notification)
        }

        /**
         * 活跃强提醒补发：只覆盖能从 DB/状态判定"应在该"的族——
         * 通用提醒（有待确认 occurrence）、专注规则（已提醒未确认）、
         * 时间点/时间段强提醒待办。日程/截止提醒行发出后即删、
         * 重复间隔待办的下次触发时间较复杂，这两族只靠 deleteIntent 兜底。
         */
        private suspend fun repostMissingStrongReminders(context: Context) {
            val app = context.applicationContext as? FocusBookApplication ?: return
            val present = NotificationManagerCompat.from(context)
                .activeNotifications.map { it.id }.toHashSet()

            val reminderRepository = app.container.reminderRepository
            reminderRepository.loadPendingOccurrences().forEach { occurrence ->
                val item = reminderRepository.find(occurrence.reminderId) ?: return@forEach
                if (!item.enabled || item.timeMode == ReminderRules.TIME_DISPLAY_ONLY) {
                    return@forEach
                }
                if (ReminderNotification.notificationId(item.id) !in present) {
                    ReminderNotification.repost(context, item.id, occurrence.scheduledAt)
                }
            }

            val store = SessionStore(context)
            app.container.focusRuleRepository.currentRules().forEach { rule ->
                if (store.getLastNotified(rule.id) != null && !store.isAcknowledged(rule.id)) {
                    val id = rule.notificationId.takeIf { it > 0 }
                        ?: NotificationIds.focusRuleFallbackNotificationId(rule.id)
                    if (id !in present) {
                        DetectionHelper.repostStrongAlert(context, rule.id)
                    }
                }
            }

            val todoRepository = app.container.todoRepository
            val now = System.currentTimeMillis()
            todoRepository.loadAll().forEach { todo ->
                val window = todo.strategy == TodoEntity.STRATEGY_WINDOW
                val strong = window || todo.notifyMode == TodoEntity.NOTIFY_STRONG
                if (!strong || !todo.enabled || todo.completedAt != null) return@forEach
                val started = todo.startAt <= now
                val notEnded = todo.endAt == null || todo.endAt!! > now
                if (!started || !notEnded) return@forEach
                val id = NotificationIds.todoNotificationId(
                    todo.id,
                    strong = true,
                    window = window
                )
                if (id !in present) {
                    TodoNotification.repost(context, todo.id)
                }
            }
        }
    }
}
