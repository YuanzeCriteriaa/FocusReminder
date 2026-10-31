package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "calendar_event_tag",
    primaryKeys = ["eventId", "tagId"],
    indices = [Index("tagId")]
)
data class CalendarEventTagCrossRef(
    val eventId: Long,
    val tagId: Long
)
