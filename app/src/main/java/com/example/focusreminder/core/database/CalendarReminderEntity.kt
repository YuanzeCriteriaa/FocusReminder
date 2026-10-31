package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "calendar_reminder",
    indices = [Index(value = ["itemType", "itemId"])]
)
data class CalendarReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val itemType: String,
    val itemId: Long,
    val offsetMinutes: Int = 0,
    val absoluteAt: Long? = null,
    val enabled: Boolean = true,
    val createdAt: Long
)
