package com.example.focusreminder

import android.content.Context
import android.content.Intent

/**
 * 负责引导开启无障碍服务——由无障碍服务承载后台检测循环，
 * 它由系统保障，不易被厂商后台策略冻结（WorkManager 在部分机型上会被取消）。
 */
object MonitorScheduler {

    /** 是否已开启无障碍服务（开启后检测由无障碍服务自动持续运行） */
    fun start(context: Context) {
        // 若无障碍未开启，则引导到系统无障碍设置页
        if (!MonitorAccessibilityService.isEnabled(context)) {
            context.startActivity(MonitorAccessibilityService.settingsIntent())
        }
        // 已开启时无需额外操作：服务 onServiceConnected 会自动开始检测
    }

    fun stop(context: Context) {
        // 关停检测：提示用户在无障碍设置里关闭本服务（或直接进入设置页）
        context.startActivity(MonitorAccessibilityService.settingsIntent())
    }

    fun isRunning(context: Context): Boolean {
        return MonitorAccessibilityService.isEnabled(context)
    }

    /** 无障碍是否已开启（供 UI 判断） */
    fun isAccessibilityEnabled(context: Context): Boolean =
        MonitorAccessibilityService.isEnabled(context)

    /** 无障碍设置页 Intent（供 UI 直接跳转） */
    fun permissionIntent(): Intent = MonitorAccessibilityService.settingsIntent()
}
