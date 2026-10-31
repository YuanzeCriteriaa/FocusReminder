package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "calendar_event",
    indices = [
        Index("categoryId"),
        Index("startAt"),
        Index(value = ["syncId"], unique = true)
    ]
)
data class CalendarEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val allDay: Boolean = false,
    val startAt: Long,
    val endAt: Long,
    val startDate: String? = null,
    val endDate: String? = null,
    val timeZoneId: String,
    val location: String? = null,
    val notes: String? = null,
    val categoryId: Long? = null,
    val color: String? = null,
    val recurrenceFrequency: String? = null,
    val recurrenceInterval: Int = 1,
    val recurrenceWeekdays: String? = null,
    val recurrenceDayOfMonth: Int? = null,
    val recurrenceMonth: Int? = null,
    val recurrenceUntil: Long? = null,
    val recurrenceCount: Int? = null,
    val enabled: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
    val syncId: String
)
