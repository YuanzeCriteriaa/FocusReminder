package com.example.focusreminder

import android.content.Context
import android.content.SharedPreferences

/**
 * 监控开关状态：记录用户是否希望监控处于运行状态。
 * 无障碍服务在检测时会检查此开关，关闭即停止检测。
 */
class MonitorState(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    companion object {
        private const val PREFS_NAME = "monitor_state"
        private const val KEY_ENABLED = "monitor_enabled"
    }
}
