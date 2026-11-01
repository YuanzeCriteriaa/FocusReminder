package com.example.focusreminder.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.notifications.data.NotificationDraftRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 只读取微信/支付宝通知，用内置或自定义规则生成待确认草稿。
 * 未命中规则、没有金额或 2 分钟内重复的通知不会落库。
 */
class PaymentNotificationListenerService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val recentNotifications = mutableMapOf<String, Long>()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        if (sbn.packageName !in NotificationDraftRepository.SUPPORTED_PACKAGES) return
        if (sbn.isOngoing) return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val now = System.currentTimeMillis()
        recentNotifications.entries.removeAll { now - it.value > RECENT_WINDOW_MILLIS }
        val key = sbn.key ?: "${sbn.packageName}:${sbn.id}:${sbn.postTime}"
        if (recentNotifications[key] != null) return
        recentNotifications[key] = now

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = buildString {
            listOf(
                Notification.EXTRA_TEXT,
                Notification.EXTRA_BIG_TEXT,
                Notification.EXTRA_SUMMARY_TEXT
            ).forEach { extraKey ->
                extras.getCharSequence(extraKey)?.toString()?.takeIf { it.isNotBlank() }?.let {
                    if (isNotEmpty()) append(' ')
                    append(it)
                }
            }
        }
        if (title.isBlank() && text.isBlank()) return

        val app = applicationContext as? FocusBookApplication ?: return
        scope.launch {
            val draftId = app.container.notificationDraftRepository.matchAndCreateDraft(
                packageName = sbn.packageName,
                title = title,
                text = text,
                postedAt = sbn.postTime
            ) ?: return@launch
            DraftNotifications.post(app, draftId, listOf(title, text).joinToString(" "))
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn?.key?.let { recentNotifications.remove(it) }
    }

    companion object {
        private const val RECENT_WINDOW_MILLIS = 10L * 60 * 1000
    }
}
