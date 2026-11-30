package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 从 .ics（Outlook 等）导入的日历事件，只读展示，不参与自建日程的编辑流程。
 * 重复事件按原始 RRULE 规则存储，查询/渲染时实时展开（见 IcsEngine）。
 * 注意：同一 UID 可能有多行（RECURRENCE-ID 修改的单次实例），uid 不加唯一索引。
 */
@Entity(
    tableName = "ics_event",
    indices = [
        Index("uid"),
        Index("startAt")
    ]
)
data class IcsEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val uid: String,
    /** RECURRENCE-ID：该行替换主事件在此时间点的一次实例（epoch millis），非实例修改为 null。 */
    val recurrenceIdAt: Long? = null,
    val sequence: Int = 0,
    val lastModified: Long? = null,
    val title: String,
    val location: String? = null,
    val description: String? = null,
    val allDay: Boolean = false,
    /** 非重复事件的实际起止；重复事件存首次实例的起止（endAt 亦即单次时长）。 */
    val startAt: Long,
    val endAt: Long,
    val timeZoneId: String,
    /** RRULE 值字符串（不含 "RRULE:" 前缀），如 "FREQ=WEEKLY;BYDAY=MO,WE"。null = 非重复。 */
    val rrule: String? = null,
    /** EXDATE 排除的实例起始时间，逗号连接的 epoch millis。 */
    val exDates: String? = null,
    /** TRANSP:TRANSPARENT（标记为"闲"），冲突检测与忙/闲渲染时区别对待。 */
    val transparent: Boolean = false,
    /** 强提醒（v2.9.14）：到点弹 Wakeup 式大卡并语音播报；ICS 导入默认开。 */
    val strongReminderEnabled: Boolean = false,
    /** 强提醒卡片底色（#RRGGBB），null = 默认深色磨砂底。 */
    val strongReminderColor: String? = null
)
