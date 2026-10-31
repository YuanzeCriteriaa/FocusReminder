package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "calendar_exception",
    indices = [Index(value = ["eventId", "occurrenceStart"], unique = true)]
)
data class CalendarExceptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val eventId: Long,
    val occurrenceStart: Long,
    val type: String,
    val overrideEventId: Long? = null,
    val createdAt: Long
)
