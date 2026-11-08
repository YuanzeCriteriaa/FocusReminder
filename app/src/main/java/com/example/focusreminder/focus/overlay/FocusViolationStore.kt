package com.example.focusreminder.focus.overlay

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 当日违规计数与快速回归窗口记录，按日期自动清零。
 * 线程约定：仅在监控服务主线程读写（与 DetectionHelper 一致）。
 */
class FocusViolationStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 今日违规次数（0 次时宽限 10 秒，1 次 5 秒，≥2 次 0 秒）。 */
    fun todaysViolations(now: Long = System.currentTimeMillis()): Int =
        prefs.getInt(violationsKey(now), 0)

    fun recordViolation(now: Long = System.currentTimeMillis()) {
        val key = violationsKey(now)
        prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
    }

    /** 记录"被送回桌面"事件，用于快速回归判定。 */
    fun markKicked(packageName: String, now: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putString(KEY_KICKED_PACKAGE, packageName)
            .putLong(KEY_KICKED_AT, now)
            .apply()
    }

    /**
     * 若当前正处于某次被踢出后的快速回归窗口内且回归的就是同一应用，
     * 加计 1 次违规并消费该窗口（每次被踢只结算一次）。
     * 刚被踢出的头几秒内使用统计事件可能还没刷新（仍显示目标应用在前台），
     * 因此 [DEBOUNCE_MILLIS] 内不做结算，避免把"回桌面的过渡期"误判为快速回归。
     */
    fun consumeQuickReturn(packageName: String, now: Long = System.currentTimeMillis()): Boolean {
        val kickedAt = prefs.getLong(KEY_KICKED_AT, 0L)
        if (kickedAt == 0L) return false
        if (now - kickedAt < DEBOUNCE_MILLIS) return false
        if (now - kickedAt > FocusOverlayPolicy.QUICK_RETURN_WINDOW_MILLIS) {
            return false
        }
        val kickedPackage = prefs.getString(KEY_KICKED_PACKAGE, null)
        if (kickedPackage != packageName) return false
        prefs.edit().remove(KEY_KICKED_AT).remove(KEY_KICKED_PACKAGE).apply()
        recordViolation(now)
        return true
    }

    private fun violationsKey(now: Long): String {
        val day = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now))
        return "$KEY_VIOLATIONS_PREFIX$day"
    }

    private companion object {
        const val PREFS_NAME = "focus_violations"
        const val KEY_VIOLATIONS_PREFIX = "violations_"
        const val KEY_KICKED_PACKAGE = "kicked_package"
        const val KEY_KICKED_AT = "kicked_at"

        /** 被踢出后等待前台事件稳定的去抖窗口。 */
        const val DEBOUNCE_MILLIS = 3_000L
    }
}
