package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "calendar_task_tag",
    primaryKeys = ["taskId", "tagId"],
    indices = [Index("tagId")]
)
data class CalendarTaskTagCrossRef(
    val taskId: Long,
    val tagId: Long
)
