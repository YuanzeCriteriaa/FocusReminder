package com.example.focusreminder.focus.overlay

/**
 * 强拦截宽限策略：宽限只随当日违规次数收紧，不可配置。
 *
 * 违规定义（v2.7.0）：
 * - 使用遮罩紧急逃生口（长按 5 秒）计 1 次；
 * - 遮罩期间按 Home/切走（等同紧急使用）计 1 次；
 * - 被强制送回桌面后 [QUICK_RETURN_WINDOW_MILLIS] 内回到同一目标应用，加计 1 次。
 * 正常等完倒计时被踢出本身不计违规。当日违规数每天清零。
 */
object FocusOverlayPolicy {

    /** 未违规时的固定宽限，不可配置。 */
    const val BASE_GRACE_SECONDS = 10

    /** 被踢出后在该窗口内回归同一应用视为快速回归，加计违规。 */
    const val QUICK_RETURN_WINDOW_MILLIS: Long = 5 * 60_000L

    /** 三档宽限：0 次 → 10 秒；1 次 → 5 秒；≥2 次 → 0 秒（通知照发，遮罩立即弹出）。 */
    fun graceSeconds(violationsToday: Int): Int = when {
        violationsToday <= 0 -> BASE_GRACE_SECONDS
        violationsToday == 1 -> BASE_GRACE_SECONDS / 2
        else -> 0
    }
}
