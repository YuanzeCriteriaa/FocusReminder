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

    /** 最近一次开启监控的时间，用于健康告警判断“从未连上”的情况。 */
    var enabledAt: Long
        get() = prefs.getLong(KEY_ENABLED_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_ENABLED_AT, value).apply()

    /** 快捷暂停截止时间；0 表示未暂停。 */
    var pausedUntil: Long
        get() = prefs.getLong(KEY_PAUSED_UNTIL, 0L)
        set(value) = prefs.edit().putLong(KEY_PAUSED_UNTIL, value).apply()

    companion object {
        private const val PREFS_NAME = "monitor_state"
        private const val KEY_ENABLED = "monitor_enabled"
        private const val KEY_ENABLED_AT = "monitor_enabled_at"
        private const val KEY_PAUSED_UNTIL = "monitor_paused_until"
    }
}
