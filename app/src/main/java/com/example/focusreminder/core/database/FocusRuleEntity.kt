package com.example.focusreminder.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "focus_rule",
    indices = [
        Index("packageName"),
        Index("enabled"),
        Index(value = ["syncId"], unique = true)
    ]
)
data class FocusRuleEntity(
    @PrimaryKey val id: Long,
    val packageName: String,
    val appLabel: String,
    val thresholdMillis: Long,
    val message: String,
    val repeatIntervalMillis: Long,
    val ackText: String?,
    val closeText: String?,
    val shortLeaveGraceMillis: Long,
    val enabled: Boolean = true,
    val createdAt: Long,
    val updatedAt: Long,
    val syncId: String
)
