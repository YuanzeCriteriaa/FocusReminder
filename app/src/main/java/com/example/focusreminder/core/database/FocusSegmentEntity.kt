package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "focus_segment",
    indices = [
        Index("ruleId"),
        Index("packageName"),
        Index("startAt"),
        Index("source")
    ]
)
data class FocusSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val ruleId: Long?,
    val packageName: String,
    val startAt: Long,
    val endAt: Long,
    val durationMillis: Long,
    val source: String,
    val createdAt: Long
)
