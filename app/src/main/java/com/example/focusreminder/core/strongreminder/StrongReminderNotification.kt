package com.example.focusreminder.core.strongreminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.core.notification.NotificationIds

/**
 * 强提醒大卡（v2.9.14）。HIGH 渠道 heads-up 横幅 + 锁屏可见；豁免免扰照弹（同 v2.9.11
 * 截止先例：不参与 QuietHours 顺延）。渠道名一次定好，发布后不可改（v2.9.11 渠道名固化教训）。
 * step① 系统富样式（BigTextStyle）；step② 换 RemoteViews 大窗格（底色/点线/胶囊按钮）。
 */
object StrongReminderNotification {
    const val CHANNEL_ID = "strong_reminder"
    const val CHANNEL_NAME = "强提醒"
    const val CHANNEL_DESC = "强提醒：Wakeup 式大卡到点提醒（课程/日程/待办/提醒通用）"

    const val ACTION_FOCUS = "com.example.focusreminder.strongreminder.ACTION_FOCUS"
    const val ACTION_TODO_DONE = "com.example.focusreminder.strongreminder.ACTION_TODO_DONE"
    const val ACTION_REMINDER_DONE = "com.example.focusreminder.strongreminder.ACTION_REMINDER_DONE"
    const val EXTRA_ITEM_ID = "strong_item_id"
    const val EXTRA_OCCURRENCE_KEY = "strong_occurrence_key"

    fun notificationId(type: String, itemId: Long, occurrenceKey: Long): Int =
        NotificationIds.strongReminderNotificationId(
            StrongReminderCard.typeCode(type), itemId, occurrenceKey
        )

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
                description = CHANNEL_DESC
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
        )
    }

    fun post(
        context: Context,
        spec: StrongCardSpec,
        ongoing: Boolean,
        deleteIntent: android.app.PendingIntent? = null
    ) {
        ensureChannel(context)
        val id = notificationId(spec.type, spec.itemId, spec.occurrenceKey)
        val colors = StrongReminderCard.colorsFor(spec.colorHex, spec.type)

        // step② 大窗格：RemoteViews 版式（标题行映射/点线/强调行/右下角/胶囊按钮），
        // DecoratedCustomViewStyle 保留系统装饰（右上角 app 图标/时间）；低版本或被
        // ColorOS 简化时回退 contentTitle/BigTextStyle 富样式。
        val views = android.widget.RemoteViews(context.packageName, com.example.focusreminder.R.layout.strong_reminder_card)
        views.setInt(com.example.focusreminder.R.id.strong_card_root, "setBackgroundColor", colors.background)
        views.setTextViewText(com.example.focusreminder.R.id.strong_headline, spec.headline)
        views.setTextColor(com.example.focusreminder.R.id.strong_headline, colors.headline)
        views.setTextViewText(com.example.focusreminder.R.id.strong_subtitle, spec.subtitle)
        views.setTextColor(com.example.focusreminder.R.id.strong_subtitle, colors.subtitle)
        views.setTextViewText(com.example.focusreminder.R.id.strong_status, spec.statusLine)
        views.setTextColor(com.example.focusreminder.R.id.strong_status, colors.status)
        views.setTextViewText(com.example.focusreminder.R.id.strong_corner, spec.cornerText)
        views.setTextColor(com.example.focusreminder.R.id.strong_corner, colors.corner)
        // 点线为文本「· · ·」，深浅底切文字色（无 View/layerType——ColorOS 会撤
        // 含 software layer 的 RemoteViews 通知）
        views.setTextColor(com.example.focusreminder.R.id.strong_dots, colors.dots)
        val focusPi = if (spec.showFocusButton) {
            actionIntent(context, ACTION_FOCUS, spec, offset = 1)
        } else null
        val donePi = if (spec.showDoneButton) {
            actionIntent(context, doneActionFor(spec.type), spec, offset = 2)
        } else null
        views.setViewVisibility(
            com.example.focusreminder.R.id.strong_btn_focus,
            if (focusPi != null) android.view.View.VISIBLE else android.view.View.GONE
        )
        views.setViewVisibility(
            com.example.focusreminder.R.id.strong_btn_done,
            if (donePi != null) android.view.View.VISIBLE else android.view.View.GONE
        )
        focusPi?.let { views.setOnClickPendingIntent(com.example.focusreminder.R.id.strong_btn_focus, it) }
        donePi?.let { views.setOnClickPendingIntent(com.example.focusreminder.R.id.strong_btn_done, it) }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            // ColorOS 对 smallIcon 为系统图标（appIcon=null）的通知会触发 fixAppIcon
            // 并快速撤掉（OplusNotificationFixHelper），必须用应用自有图标
            .setSmallIcon(com.example.focusreminder.R.drawable.ic_launcher_foreground)
            .setContentTitle(spec.headline)
            .setContentText(listOf(spec.subtitle, spec.statusLine).filter { it.isNotBlank() }.joinToString(" · "))
            .setStyle(
                NotificationCompat.DecoratedCustomViewStyle()
            )
            .setCustomBigContentView(views)
            .setCustomContentView(views)
            .setContentIntent(openIntent(context, spec))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            // 同卡换文案静默；首次弹出照常响铃横幅。
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(false)
        spec.colorHex?.let { hex ->
            runCatching { builder.setColor(Color.parseColor(hex)) }
        }
        if (ongoing) {
            builder.setOngoing(true)
        }
        try {
            val manager = NotificationManagerCompat.from(context)
            // 不用 cancel+notify 强制响铃：cancel 异步生效，连环 post 时迟到的 cancel 会
            // 撤掉后发的 notify（实测弹后秒撤）。响铃交给 OnlyAlertOnce 开关——
            // 静默更新=true；首弹/间隔型到点=false（每次 notify 都响）。
            val notification = builder.setOnlyAlertOnce(spec.silent).build()
            if (deleteIntent != null) notification.deleteIntent = deleteIntent
            android.util.Log.d("StrongRem", "notify id=$id silent=${spec.silent}")
            manager.notify(id, notification)
        } catch (_: SecurityException) {
            // 未授予通知权限时静默失败
        }
    }

    fun cancel(context: Context, type: String, itemId: Long, occurrenceKey: Long) {
        NotificationManagerCompat.from(context)
            .cancel(notificationId(type, itemId, occurrenceKey))
    }

    private fun doneActionFor(type: String): String = when (type) {
        StrongReminderCard.TYPE_TODO -> ACTION_TODO_DONE
        else -> ACTION_REMINDER_DONE
    }

    private fun openIntent(context: Context, spec: StrongCardSpec): PendingIntent =
        PendingIntent.getActivity(
            context,
            notificationId(spec.type, spec.itemId, spec.occurrenceKey),
            Intent(context, ComposeShellActivity::class.java).apply {
                putExtra(ComposeShellActivity.EXTRA_ROUTE, spec.route)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun actionIntent(
        context: Context,
        action: String,
        spec: StrongCardSpec,
        offset: Int
    ): PendingIntent = PendingIntent.getBroadcast(
        context,
        notificationId(spec.type, spec.itemId, spec.occurrenceKey) + offset,
        Intent(context, StrongReminderActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_ITEM_ID, spec.itemId)
            putExtra(EXTRA_OCCURRENCE_KEY, spec.occurrenceKey)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}
