package com.example.focusreminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 开机/重启后自动恢复监控服务。
 */
class StartupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            MonitorScheduler.start(context)   // 开机后恢复 WorkManager 周期性检测
        }
    }
}
