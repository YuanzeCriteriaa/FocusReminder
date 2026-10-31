package com.example.focusreminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.focusreminder.focus.service.HealthCheckScheduler

/**
 * 开机/重启后只恢复监控状态与健康检查，不启动设置页或 Activity。
 */
class StartupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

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
