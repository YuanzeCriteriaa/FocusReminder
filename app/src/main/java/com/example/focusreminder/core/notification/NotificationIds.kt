package com.example.focusreminder.core.notification

/**
 * 跨模块通知 ID 分段，避免专注、日历、记账、系统告警互相覆盖。
 * 规则类通知使用各模块的小整数段；固定摘要使用 90xxx。
 */
object NotificationIds {
    const val FOCUS_RULE_START = 1
    const val FOCUS_RULE_END = 9_999

    const val CALENDAR_START = 10_000
    const val CALENDAR_END = 19_999

    const val BOOKKEEPING_START = 20_000
    const val BOOKKEEPING_END = 29_999

    const val REMINDER_START = 30_000
    const val REMINDER_END = 39_999

    const val TODO_STRONG_START = 40_000
    const val TODO_STRONG_END = 40_999
    const val TODO_NORMAL_START = 41_000
    const val TODO_NORMAL_END = 41_999
    const val TODO_WINDOW_START = 42_000
    const val TODO_WINDOW_END = 42_999

    const val HEALTH = 90_001
    const val DAILY_SUMMARY = 90_002
    const val BOOK_DRAFT = 90_003

    /**
     * 强提醒覆盖的 ID 段：专注规则提醒、日历事件提醒、定时条目提醒、
     * 健康告警与强提醒代办。这些通知不可划掉，进入 APP 时统一定点清理；
     * 每日汇总（90_002）、支付草稿（90_003）与普通代办不在其列。
     * 「时间段」代办的常驻通知（42xxx）也不在此列：它应持续到窗口结束，
     * 进入 APP 只完成操作，不应提前撤掉常驻提醒。
     */
    fun isStrongReminderId(id: Int): Boolean =
        id == HEALTH ||
            id in FOCUS_RULE_START..FOCUS_RULE_END ||
            id in CALENDAR_START..CALENDAR_END ||
            id in REMINDER_START..REMINDER_END ||
            id in TODO_STRONG_START..TODO_STRONG_END

    /** 代办通知 ID：强提醒、普通与时间段常驻分开，避免互相覆盖。 */
    fun todoNotificationId(todoId: Long, strong: Boolean, window: Boolean = false): Int {
        val offset = ((todoId % 999L) + 999L) % 999L
        return when {
            window -> TODO_WINDOW_START + offset.toInt()
            strong -> TODO_STRONG_START + offset.toInt()
            else -> TODO_NORMAL_START + offset.toInt()
        }
    }
}
