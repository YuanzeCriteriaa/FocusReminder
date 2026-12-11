package com.example.focusreminder.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.core.notification.PageDisplayConfig
import com.example.focusreminder.notifications.data.NotificationDraftRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object DraftNotifications {

    private const val CHANNEL_ID = "book_draft"

    fun post(context: Context, draftId: Long, preview: String) {
        // 记账页「隐藏·静默」时只停草稿弹窗：采集照跑，草稿照进库，仅不响铃。
        if (PageDisplayConfig.isDisturbancePaused(context, PageDisplayConfig.Page.BOOKKEEPING)) return
        ensureChannel(context)
        val notificationId = NotificationDraftRepository.draftNotificationId(draftId)

        val openIntent = Intent(context, ComposeShellActivity::class.java).apply {
            putExtra(ComposeShellActivity.EXTRA_ROUTE, "bookkeeping")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            notificationId * 10 + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val ignoreIntent = Intent(context, DraftActionReceiver::class.java).apply {
            action = DraftActionReceiver.ACTION_IGNORE
            putExtra(DraftActionReceiver.EXTRA_DRAFT_ID, draftId)
            putExtra(DraftActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val ignorePending = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 2,
            ignoreIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("发现一笔支付通知")
            .setContentText(preview.take(100))
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview.take(300)))
            .setContentIntent(contentIntent)
            .addAction(0, "忽略", ignorePending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }

    fun cancel(context: Context, notificationId: Int) {
        NotificationManagerCompat.from(context).cancel(notificationId)
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "记账草稿",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "从微信/支付宝支付通知生成的待确认记账草稿"
            }
        )
    }
}

class DraftActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_IGNORE) return
        val draftId = intent.getLongExtra(EXTRA_DRAFT_ID, -1L)
        if (draftId <= 0L) return
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
        val app = context.applicationContext as? FocusBookApplication ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.container.notificationDraftRepository.ignoreDraft(draftId)
                if (notificationId != 0) DraftNotifications.cancel(context, notificationId)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_IGNORE = "com.example.focusreminder.notifications.ACTION_IGNORE_DRAFT"
        const val EXTRA_DRAFT_ID = "draft_id"
        const val EXTRA_NOTIFICATION_ID = "notification_id"
    }
}
