package com.example.focusreminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.focusreminder.focus.service.HealthCheckScheduler
import kotlinx.coroutines.launch

/**
 * 开机/重启或应用更新后恢复监控状态、健康检查、日历提醒和代办，不启动设置页或 Activity。
 */
class StartupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (
            intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val app = context.applicationContext as? FocusBookApplication
        if (app != null) {
            app.container.appScope.launch {
                app.container.calendarRepository.rescheduleAll(context)
                app.container.reminderRepository.rescheduleAll()
                app.container.todoRepository.rescheduleAll()
            }
        }

        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) return

        val state = MonitorState(context)
        if (!state.enabled) {
            HealthCheckScheduler.cancel(context)
            return
        }

        if (state.pausedUntil > System.currentTimeMillis()) {
            HealthCheckScheduler.cancel(context)
        } else {
            HealthCheckScheduler.schedule(context)
        }
    }
}
