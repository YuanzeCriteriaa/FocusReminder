package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 待办：一次性待办（拿快递、买东西等），确认完成后不再提醒。
 * 完成前按所选策略提醒：
 * - INTERVAL：从 startAt 起每 intervalCount×intervalUnit 提醒一次，直到完成
 * - TIME_POINT：startAt 时刻提醒一次
 * - WINDOW：[startAt, endAt] 窗口内通知常驻，出窗自动停
 * notifyMode 仅影响 INTERVAL / TIME_POINT；WINDOW 恒为常驻不可划掉。
 */
@Entity(tableName = "todo")
data class TodoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val notes: String? = null,
    val strategy: String = STRATEGY_INTERVAL,
    val startAt: Long,
    val endAt: Long? = null,
    val intervalCount: Int? = null,
    val intervalUnit: String? = null,
    val notifyMode: String = NOTIFY_NORMAL,
    val completedAt: Long? = null,
    val enabled: Boolean = true,
    val createdAt: Long = 0L,
    /** 外部来源唯一键（如 Canvas 作业 "canvas:<assignment_id>"），用于重复导入对账；本地手建为 null */
    val externalKey: String? = null,
    /** 强提醒（v2.9.14）：到点弹 Wakeup 式大卡并语音播报，替代原待办通知。 */
    val strongReminderEnabled: Boolean = false,
    /** 强提醒卡片底色（#RRGGBB），null = 默认深色磨砂底。 */
    val strongReminderColor: String? = null
) {
    companion object {
        const val STRATEGY_INTERVAL = "INTERVAL"
        const val STRATEGY_TIME_POINT = "TIME_POINT"
        const val STRATEGY_WINDOW = "WINDOW"

        const val NOTIFY_NORMAL = "NORMAL"
        const val NOTIFY_STRONG = "STRONG"

        const val UNIT_HOUR = "HOUR"
        const val UNIT_DAY = "DAY"
    }
}
