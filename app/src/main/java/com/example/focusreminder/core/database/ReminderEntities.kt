package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 通用提醒定义。日期与时间计划分开保存：
 * - dateMode: SINGLE / RANGE / RECURRING
 * - timeMode: TIMES / INTERVAL / DISPLAY_ONLY
 */
@Entity(
    tableName = "reminder_item",
    indices = [
        Index("enabled"),
        Index("startDate"),
        Index(value = ["syncId"], unique = true)
    ]
)
data class ReminderItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String? = null,
    val notes: String? = null,
    val dateMode: String,
    val startDate: String,
    val endDate: String? = null,
    val recurrenceType: String? = null,
    val recurrenceWeekdays: String? = null,
    val intervalValue: Int = 1,
    val timeMode: String,
    val timeMinutes: String? = null,
    val intervalStartMinute: Int? = null,
    val intervalEndMinute: Int? = null,
    val intervalMinutes: Int? = null,
    val advanceMinutes: Int = 0,
    val snoozeMinutes: Int = 10,
    val maxSnooze: Int = -1,
    val dismissMode: String = DISMISS_STICKY,
    val enabled: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
    val syncId: String,
    /** 强提醒（v2.9.14）：到点弹 Wakeup 式大卡并语音播报，替代原提醒通知（生命周期照搬本条目设置）。 */
    val strongReminderEnabled: Boolean = false,
    /** 强提醒卡片底色（#RRGGBB），null = 默认深色磨砂底。 */
    val strongReminderColor: String? = null
) {
    companion object {
        const val DISMISS_STICKY = "STICKY"
        const val DISMISS_SWIPE_SNOOZE = "SWIPE_SNOOZE"
    }
}

/**
 * 单次触发实例。只为已经触发过的周期建行；未来周期按定义动态计算。
 * phase: ADVANCE / ON_TIME / REPEAT
 * status: PENDING / DONE / MISSED / SKIPPED
 */
@Entity(
    tableName = "reminder_occurrence",
    indices = [
        Index("reminderId"),
        Index("scheduledAt"),
        Index("status"),
        Index("nextAlertAt"),
        Index(value = ["reminderId", "scheduledAt"], unique = true)
    ]
)
data class ReminderOccurrenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val reminderId: Long,
    val scheduledAt: Long,
    val phase: String = PHASE_ON_TIME,
    val status: String = STATUS_PENDING,
    val repeatCount: Int = 0,
    val nextAlertAt: Long? = null,
    val lastAlertAt: Long? = null,
    val completedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long
) {
    companion object {
        const val PHASE_ADVANCE = "ADVANCE"
        const val PHASE_ON_TIME = "ON_TIME"
        const val PHASE_REPEAT = "REPEAT"

        const val STATUS_PENDING = "PENDING"
        const val STATUS_DONE = "DONE"
        const val STATUS_MISSED = "MISSED"
        const val STATUS_SKIPPED = "SKIPPED"
    }
}
