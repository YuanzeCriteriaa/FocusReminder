package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "calendar_task",
    indices = [
        Index("categoryId"),
        Index("dueAt"),
        Index("completedAt"),
        Index(value = ["syncId"], unique = true)
    ]
)
data class CalendarTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val allDay: Boolean = false,
    val dueAt: Long? = null,
    val dueDate: String? = null,
    val priority: String = "MEDIUM",
    val completedAt: Long? = null,
    val categoryId: Long? = null,
    val notes: String? = null,
    val recurrenceFrequency: String? = null,
    val recurrenceInterval: Int = 1,
    val recurrenceWeekdays: String? = null,
    val recurrenceDayOfMonth: Int? = null,
    val recurrenceMonth: Int? = null,
    val recurrenceUntil: Long? = null,
    val recurrenceCount: Int? = null,
    val enabled: Boolean = true,
    /** 进常驻汇总（与作业共用 200_001）：全天截止（无时刻）强制 false。 */
    val summaryEnabled: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val syncId: String
)
