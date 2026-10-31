package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "calendar_completion_log",
    indices = [Index(value = ["taskId", "occurrenceDue"], unique = true)]
)
data class CalendarCompletionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val taskId: Long,
    val occurrenceDue: Long,
    val status: String,
    val completedAt: Long,
    val note: String? = null
)
