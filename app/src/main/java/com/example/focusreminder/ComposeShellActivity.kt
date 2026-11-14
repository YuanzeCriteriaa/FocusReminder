package com.example.focusreminder

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.app.NotificationManagerCompat
import com.example.focusreminder.bookkeeping.ui.BookkeepingNavigation
import com.example.focusreminder.calendar.ui.CalendarNavigation
import com.example.focusreminder.calendar.ui.CalendarPageNavigation
import com.example.focusreminder.core.notification.NotificationIds
import com.example.focusreminder.core.ui.theme.FocusBookTheme
import com.example.focusreminder.ui.FocusBookShell
import com.example.focusreminder.ui.ShellNavigation
import java.time.LocalDate
import kotlinx.coroutines.launch

/**
 * v2 Compose 壳。阶段 0 只用于验证导航与主题；
 * 阶段 1 完成后会替换 MainActivity 成为默认入口。
 */
class ComposeShellActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val route = handleIntent(intent)
        setContent {
            FocusBookTheme {
                FocusBookShell(startRoute = route)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val route = handleIntent(intent)
        ShellNavigation.request(route)
    }

    override fun onResume() {
        super.onResume()
        isForeground = true
        dismissStrongReminders()
    }

    override fun onPause() {
        super.onPause()
        isForeground = false
    }

    /**
     * 强提醒的唯一结束入口：进入 APP 即取消所有提醒类通知。
     * 专注超时提醒同时视同“确认”，重置计时，避免回到目标应用后立刻再次弹出。
     */
    private fun dismissStrongReminders() {
        val nm = NotificationManagerCompat.from(this)
        nm.activeNotifications
            .filter { NotificationIds.isStrongReminderId(it.id) }
            .forEach { nm.cancel(it.id) }

        val app = application as? FocusBookApplication ?: return
        app.container.appScope.launch {
            val store = SessionStore(applicationContext)
            app.container.focusRuleRepository.currentRules().forEach { rule ->
                if (store.getLastNotified(rule.id) != null && !store.isAcknowledged(rule.id)) {
                    store.markAcknowledged(rule.id)
                    store.resetTiming(rule.id)
                }
            }
        }
    }

    private fun handleIntent(intent: Intent?): String {
        if (intent == null) return "focus"
        val route = intent.getStringExtra(EXTRA_ROUTE) ?: "focus"
        intent.getStringExtra(EXTRA_CALENDAR_DATE)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?.let(CalendarNavigation::request)
        intent.getStringExtra(EXTRA_PREFILL_CATEGORY)
            ?.let { runCatching { it.toLong() }.getOrNull() }
            ?.let(BookkeepingNavigation::requestPrefill)
        intent.getStringExtra(EXTRA_CALENDAR_PAGE)
            ?.let { runCatching { it.toInt() }.getOrNull() }
            ?.let(CalendarPageNavigation::request)
        return route
    }

    companion object {
        const val EXTRA_ROUTE = "open_route"
        const val EXTRA_CALENDAR_DATE = "calendar_date"
        const val EXTRA_PREFILL_CATEGORY = "prefill_category_id"
        const val EXTRA_CALENDAR_PAGE = "calendar_page"

        /** APP 是否在前台；强提醒补发（HealthCheckReceiver）用它避免通知弹回。 */
        @Volatile
        var isForeground: Boolean = false
            private set
    }
}
