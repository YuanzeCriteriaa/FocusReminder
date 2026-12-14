package com.example.focusreminder.todo.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.core.database.TodoEntity
import com.example.focusreminder.core.notification.NotificationIds
import com.example.focusreminder.core.notification.NotificationRules
import com.example.focusreminder.core.notification.PageDisplayConfig
import com.example.focusreminder.core.notification.StickyRepostReceiver
import com.example.focusreminder.core.strongreminder.StrongCardSpec
import com.example.focusreminder.core.strongreminder.StrongNameRules
import com.example.focusreminder.core.strongreminder.StrongReminderCard
import com.example.focusreminder.core.strongreminder.StrongReminderConfig
import com.example.focusreminder.core.strongreminder.StrongReminderNotification
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 待办通知。普通：到点响一次、可划掉；强提醒：常驻不可划掉（划掉重发），
 * 进入 APP 统一清理。窗口策略恒为常驻、只响一次。
 * v2.9.14：条目开「强提醒」的到点不再发本通知，改弹 Wakeup 式大卡（见 post 入口拦截）。
 */
object TodoNotification {

    const val CHANNEL_NORMAL = "todo_normal"
    const val CHANNEL_STRONG = "todo_strong"

    fun post(context: Context, todo: TodoEntity) {
        // 待办随日历页：日历页「隐藏·静默」时到点不弹（普通/强卡一并拦），数据不动。
        if (PageDisplayConfig.isDisturbancePaused(context, PageDisplayConfig.Page.CALENDAR)) return
        if (todo.strongReminderEnabled && StrongReminderConfig.load(context).masterEnabled) {
            postStrong(context, todo)
            return
        }
        // v2.11.0 通知规则：待办总开关关=普通/常驻强通知停弹（Wakeup 大卡已在上分支放行）。
        if (!NotificationRules.load(context).todo) return
        ensureChannels(context)
        val window = todo.strategy == TodoEntity.STRATEGY_WINDOW
        val strong = window || todo.notifyMode == TodoEntity.NOTIFY_STRONG
        val notificationId = NotificationIds.todoNotificationId(todo.id, strong, window)
        val builder = baseBuilder(context, todo)
            .setContentIntent(openIntent(context))

        if (strong) {
            builder.setChannelId(CHANNEL_STRONG)
                .setOngoing(true)
                .setAutoCancel(false)
        } else {
            builder.setChannelId(CHANNEL_NORMAL)
                .setOngoing(false)
                .setAutoCancel(true)
        }

        val notification = builder.build()
        if (strong) {
            notification.deleteIntent = StickyRepostReceiver.deleteIntent(
                context,
                StickyRepostReceiver.ACTION_REPOST_TODO,
                notificationId
            ) {
                putExtra(StickyRepostReceiver.EXTRA_TODO_ID, todo.id)
            }
        }

        try {
            val manager = NotificationManagerCompat.from(context)
            manager.cancel(notificationId)
            manager.notify(notificationId, notification)
        } catch (_: SecurityException) {
            // 未授予通知权限时静默失败
        }
    }

    fun cancel(context: Context, todoId: Long) {
        NotificationManagerCompat.from(context).run {
            cancel(NotificationIds.todoNotificationId(todoId, strong = true))
            cancel(NotificationIds.todoNotificationId(todoId, strong = false))
            cancel(NotificationIds.todoNotificationId(todoId, strong = true, window = true))
            // v2.9.14：待办大卡固定 id（occurrenceKey=0），一并清理
            cancel(StrongReminderNotification.notificationId(StrongReminderCard.TYPE_TODO, todoId, 0L))
        }
    }

    /**
     * 强提醒待办大卡（v2.9.14）：替代原待办通知；豁免免扰（调用侧 TodoReceiver/
     * TodoRepository 已跳过 QuietHours 顺延）。occurrenceKey 恒 0：同一条目一张卡，
     * 间隔型每次到点 cancel+重发（每次响铃）；完成/窗末撤卡按同 id 对上。
     */
    private fun postStrong(context: Context, todo: TodoEntity) {
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val config = StrongReminderConfig.load(context)
        val rule = StrongNameRules.get(context, StrongReminderCard.TYPE_TODO, todo.title)
        val timeText = strategyText(todo)
        val template = rule?.template
        // 待办到点即弹：规则模板直接作为状态行文本（{分钟} 无意义，渲染清空），无规则用默认
        val statusLine = template?.takeIf { it.isNotBlank() }
            ?.let { StrongReminderCard.renderTemplate(it, todo.title, null, null) }
            ?: "到待办时间"
        val ttsText = rule?.ttsTemplate?.takeIf { it.isNotBlank() }
            ?.replace("{标题}", todo.title) ?: "${todo.title}，到待办时间"
        val spec = StrongCardSpec(
            type = StrongReminderCard.TYPE_TODO,
            typeCode = StrongReminderCard.typeCode(StrongReminderCard.TYPE_TODO),
            itemId = todo.id,
            occurrenceKey = 0L,
            headline = StrongReminderCard.headlineFor(
                StrongReminderCard.TYPE_TODO, todo.title, null, todo.startAt, todo.endAt, false, zone
            ),
            subtitle = StrongReminderCard.subtitleFor(StrongReminderCard.TYPE_TODO, todo.title, timeText),
            statusLine = statusLine,
            cornerText = timeText,
            colorHex = todo.strongReminderColor,
            route = "calendar",
            showFocusButton = false,
            showDoneButton = true,
            ttsText = ttsText,
            silent = false
        )
        StrongReminderNotification.post(context, spec, ongoing = true)
    }

    /** 划掉后的重发恢复：待办已删除/完成/停用则不恢复。 */
    suspend fun repost(context: Context, todoId: Long) {
        if (todoId <= 0L) return
        val app = context.applicationContext as? FocusBookApplication ?: return
        val todo = app.container.todoRepository.find(todoId) ?: return
        if (!todo.enabled || todo.completedAt != null) return
        post(context, todo)
    }

    fun strategyText(todo: TodoEntity): String = when (todo.strategy) {
        TodoEntity.STRATEGY_TIME_POINT ->
            "时间点 · ${TIME_FORMAT.format(Instant.ofEpochMilli(todo.startAt))}"
        TodoEntity.STRATEGY_WINDOW -> {
            val end = todo.endAt?.let { " – ${TIME_FORMAT.format(Instant.ofEpochMilli(it))}" } ?: ""
            "时间段 · ${TIME_FORMAT.format(Instant.ofEpochMilli(todo.startAt))}$end"
        }
        else -> {
            val count = todo.intervalCount ?: 1
            val unit = if (todo.intervalUnit == TodoEntity.UNIT_DAY) "天" else "小时"
            val start = TIME_FORMAT.format(Instant.ofEpochMilli(todo.startAt))
            "每 $count $unit · ${start}起"
        }
    }

    private fun baseBuilder(context: Context, todo: TodoEntity): NotificationCompat.Builder {
        val text = buildString {
            append(strategyText(todo))
            todo.notes?.trim()?.takeIf { it.isNotBlank() }?.let { append("\n").append(it) }
        }
        return NotificationCompat.Builder(context, CHANNEL_NORMAL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(todo.title.ifBlank { "待办" })
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOnlyAlertOnce(todo.strategy == TodoEntity.STRATEGY_WINDOW)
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

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_NORMAL, "待办提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "待办事项到点提醒"
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_STRONG, "待办强提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "待办强提醒：通知常驻，进入 APP 后结束"
            }
        )
    }

    private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
        .withZone(ZoneId.systemDefault())
}
