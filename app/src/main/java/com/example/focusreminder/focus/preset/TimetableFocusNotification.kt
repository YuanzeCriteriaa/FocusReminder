package com.example.focusreminder.focus.preset

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.core.notification.NotificationIds
import com.example.focusreminder.core.notification.PageDisplayConfig
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 课表联动专注的轻量告知通知：自动开启上课模式时发一条，可点跳专注页、
 * 可划掉不弹回（不挂 StickyRepostReceiver，不参与强提醒族重建）。
 * 独立渠道 IMPORTANCE_DEFAULT，不混入专注 HIGH 强提醒渠道。
 */
object TimetableFocusNotification {

    const val CHANNEL_ID = "timetable_focus"
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

    fun post(context: Context, classTitle: String, endAtMillis: Long) {
        // 课表联动属监控页：监控页「隐藏·静默」时自动开启照跑，只停告知通知。
        if (PageDisplayConfig.isDisturbancePaused(context, PageDisplayConfig.Page.MONITOR)) return
        ensureChannel(context)
        val notificationId = NotificationIds.TIMETABLE_FOCUS
        val endTime = timeFmt.format(Instant.ofEpochMilli(endAtMillis).atZone(ZoneId.systemDefault()))
        val openIntent = Intent(context, ComposeShellActivity::class.java).apply {
            putExtra(ComposeShellActivity.EXTRA_ROUTE, "focus")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            context,
            notificationId * 10 + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("已自动开启上课专注 · $classTitle")
            .setContentText("下课 $endTime 自动结束")
            .setContentIntent(openPi)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            // 轻通知：可划掉、点击进入后消失，不参与强提醒清理
            .setOngoing(false)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(notificationId, notification) }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "课表联动监控",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "按课表自动开启/结束监控的通知"
        }
        manager.createNotificationChannel(channel)
    }
}
